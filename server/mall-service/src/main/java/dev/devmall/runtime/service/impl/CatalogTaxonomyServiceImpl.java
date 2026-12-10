package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.CatalogTaxonomyMapper;
import dev.devmall.runtime.mapper.CatalogTaxonomyMapper.Row;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.CatalogTaxonomyService;
import dev.devmall.runtime.service.StorePolicy;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CatalogTaxonomyServiceImpl implements CatalogTaxonomyService {
    private final CatalogTaxonomyMapper mapper;
    private final StorePolicy policy;
    private final Ids ids;
    private final TransactionTemplate transactions;

    public CatalogTaxonomyServiceImpl(CatalogTaxonomyMapper mapper, StorePolicy policy, Ids ids,
            @Qualifier("productTx") TransactionTemplate transactions) {
        this.mapper = mapper;
        this.policy = policy;
        this.ids = ids;
        this.transactions = transactions;
    }

    @Override
    public Page list(Kind kind, long after, String keyword) {
        shop();
        var rows = mapper.page(kind, after, CatalogInput.text(keyword, MAX_NAME, true), PAGE_SIZE + 1);
        var items = rows.stream().limit(PAGE_SIZE).map(CatalogTaxonomyServiceImpl::item).toList();
        return new Page(items, rows.size() > PAGE_SIZE ? items.getLast().id() : null);
    }

    @Override
    public Options options() {
        shop();
        var categories = mapper.options(Kind.CATEGORY).stream().map(row -> new CatalogService.Category(
            Long.toString(row.id()), Objects.toString(row.parent(), null), row.name())).toList();
        var brands = mapper.options(Kind.BRAND).stream().map(row -> new CatalogService.Brand(
            Long.toString(row.id()), row.name())).toList();
        return new Options(categories, brands);
    }

    @Override
    public History history(Kind kind, long id, Long before) {
        long shop = shop();
        if (mapper.findItem(kind, id).isEmpty()) throw Fault.missing();
        var rows = mapper.history(shop, kind, id, before, PAGE_SIZE + 1);
        var entries = rows.stream().limit(PAGE_SIZE).map(row -> new Revision(Long.toString(row.version()), row.name(),
            row.sortNo(), row.active(), Long.toString(row.actor()), row.created().getTime())).toList();
        return new History(entries, rows.size() > PAGE_SIZE ? entries.getLast().version() : null);
    }

    @Override
    public Item create(long actor, Kind kind, Long parent, String name, long sortNo) {
        if (kind == Kind.BRAND && parent != null) throw Fault.bad("INVALID_INPUT");
        validateSort(kind, sortNo);
        String clean = CatalogInput.text(name, MAX_NAME, false);
        long shop = shop();
        try {
            return Objects.requireNonNull(transactions.execute(status -> {
                lockStore(shop);
                if (kind == Kind.CATEGORY) requireActiveRoot(parent);
                var row = new Row(ids.next(), parent, clean, sortNo, true, 0);
                ensureUnique(kind, row);
                if (mapper.create(kind, row) != 1 || mapper.record(kind, shop, actor, row) != 1) throw Fault.unavailable();
                return item(row);
            }));
        } catch (DuplicateKeyException collision) {
            throw Fault.conflict("TAXONOMY_DUPLICATE_NAME");
        }
    }

    @Override
    public Item update(long actor, Kind kind, long id, long version, String name, long sortNo, boolean active) {
        validateSort(kind, sortNo);
        String clean = CatalogInput.text(name, MAX_NAME, false);
        long shop = shop();
        try {
            return Objects.requireNonNull(transactions.execute(status -> {
                lockStore(shop);
                var current = mapper.lockItem(kind, id).orElseThrow(Fault::missing);
                if (kind == Kind.CATEGORY && current.parent() == null) throw Fault.bad("TAXONOMY_ROOT_READ_ONLY");
                if (current.version() != version) throw Fault.conflict("TAXONOMY_CHANGED");
                if (current.name().equals(clean) && current.sortNo() == sortNo && current.active() == active) return item(current);
                if (kind == Kind.CATEGORY && active && !current.active()) requireActiveRoot(current.parent());
                var row = new Row(id, current.parent(), clean, sortNo, active, version + 1);
                if (!clean.equals(current.name())) ensureUnique(kind, row);
                if (mapper.update(kind, row, version) != 1 || mapper.record(kind, shop, actor, row) != 1) throw Fault.unavailable();
                return item(row);
            }));
        } catch (DuplicateKeyException collision) {
            throw Fault.conflict("TAXONOMY_DUPLICATE_NAME");
        }
    }

    private long shop() {
        if (policy.legacy()) throw Fault.missing();
        return policy.requiredShop();
    }

    private void lockStore(long shop) {
        // Serialize category name changes under the same store, including names with no existing row.
        mapper.lockStore(shop).orElseThrow(Fault::unavailable);
    }

    private void requireActiveRoot(Long parent) {
        if (parent == null || !mapper.activeRoot(parent)) throw Fault.bad("TAXONOMY_INVALID_PARENT");
    }

    private void ensureUnique(Kind kind, Row row) {
        if (mapper.duplicate(kind, row)) throw Fault.conflict("TAXONOMY_DUPLICATE_NAME");
    }

    private static void validateSort(Kind kind, long sortNo) {
        if (sortNo < 0 || sortNo > MAX_SORT || (kind == Kind.BRAND && sortNo != 0)) throw Fault.bad("INVALID_INPUT");
    }

    private static Item item(Row row) {
        return new Item(Long.toString(row.id()), Objects.toString(row.parent(), null), row.name(), row.sortNo(),
            row.active(), Long.toString(row.version()));
    }
}
