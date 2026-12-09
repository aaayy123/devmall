package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.CatalogEditMapper;
import dev.devmall.runtime.mapper.CatalogEditMapper.Fields;
import dev.devmall.runtime.mapper.CatalogEditMapper.Product;
import dev.devmall.runtime.service.CatalogEditService;
import dev.devmall.runtime.service.StorePolicy;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CatalogEditServiceImpl implements CatalogEditService {
    private final CatalogEditMapper mapper;
    private final StorePolicy policy;
    private final Ids ids;
    private final TransactionTemplate readTransactions;
    private final TransactionTemplate writeTransactions;

    public CatalogEditServiceImpl(CatalogEditMapper mapper, StorePolicy policy, Ids ids,
            @Qualifier("productReadTx") TransactionTemplate readTransactions,
            @Qualifier("productTx") TransactionTemplate writeTransactions) {
        this.mapper = mapper;
        this.policy = policy;
        this.ids = ids;
        this.readTransactions = readTransactions;
        this.writeTransactions = writeTransactions;
    }

    @Override
    public Editor read(long product, long afterSku) {
        long shop = policy.requiredShop();
        return Objects.requireNonNull(readTransactions.execute(tx -> {
            var row = mapper.read(shop, product).orElseThrow(Fault::missing);
            var rows = mapper.page(shop, product, afterSku, PAGE_SIZE + 1);
            var variants = rows.stream().limit(PAGE_SIZE).map(v -> new Variant(Long.toString(v.id()),
                v.spec(), v.saleCents(), v.listCents(), v.enabled())).toList();
            String nextSku = rows.size() > PAGE_SIZE ? variants.getLast().id() : null;
            return new Editor(Long.toString(row.id()), Long.toString(row.version()), row.status(),
                Long.toString(row.category()), Objects.toString(row.brand(), null), row.name(), row.summary(), variants, nextSku);
        }));
    }

    @Override
    public Saved save(long actor, long product, Edit input) {
        long shop = policy.requiredShop();
        var fields = new Fields(input.category(), input.brand(), CatalogInput.text(input.name(), 128, false),
            CatalogInput.text(input.summary(), 255, true));
        var edits = normalizedVariants(input.variants());
        var additions = edits.stream().filter(v -> v.id() == null).toList();
        return Objects.requireNonNull(writeTransactions.execute(tx -> {
            var current = mapper.lockProduct(shop, product).orElseThrow(Fault::missing);
            if (current.version() != input.version()) throw Fault.conflict("CATALOG_EDIT_CONFLICT");
            if (!additions.isEmpty()) {
                if (current.status() != 0) throw Fault.conflict("PRODUCT_NOT_DRAFT");
                if (mapper.countVariants(shop, product) > PAGE_SIZE - additions.size()) {
                    throw Fault.conflict("CATALOG_SKU_LIMIT");
                }
            }
            validateTaxonomy(current, fields);
            var oldFields = new Fields(current.category(), current.brand(), current.name(), current.summary());
            boolean metadataChanged = !oldFields.equals(fields);
            int changed = updateVariants(shop, current, edits);
            insertVariants(shop, product, additions);
            changed += additions.size();
            if (!metadataChanged && changed == 0) return saved(current, current.version());

            long price = changed == 0 ? current.displayPrice()
                : mapper.minimumPrice(shop, product, current.status() != 0).orElse(current.displayPrice());
            long version = current.version() + 1;
            var audit = new CatalogEditMapper.Audit(actor, version, metadataChanged, changed, current.displayPrice(), price);
            if (mapper.updateProduct(shop, product, current.version(), fields, price) != 1
                    || mapper.record(shop, product, audit) != 1) {
                throw Fault.unavailable();
            }
            return saved(current, version);
        }));
    }

    private void validateTaxonomy(Product current, Fields fields) {
        if (current.category() != fields.category() && mapper.activeCategory(fields.category()).isEmpty()) {
            throw Fault.bad("INVALID_CATALOG_CATEGORY");
        }
        if (fields.brand() != null && !Objects.equals(current.brand(), fields.brand()) && mapper.activeBrand(fields.brand()).isEmpty()) {
            throw Fault.bad("INVALID_CATALOG_BRAND");
        }
    }

    private int updateVariants(long shop, Product product, List<VariantEdit> edits) {
        int changed = 0;
        var renamed = new HashSet<String>();
        for (var edit : edits) {
            if (edit.id() == null) continue;
            var current = mapper.variant(shop, product.id(), edit.id()).orElseThrow(Fault::missing);
            String spec = Objects.requireNonNullElse(edit.spec(), current.spec());
            if (product.status() != 0 && !current.spec().equals(spec)) {
                throw Fault.conflict("CATALOG_SPEC_LOCKED");
            }
            var replacement = new CatalogEditMapper.Variant(edit.id(), spec, edit.saleCents(), edit.listCents(), current.enabled());
            if (!current.equals(replacement)) {
                if (mapper.updateVariant(shop, product.id(), replacement) != 1) throw Fault.unavailable();
                if (!current.spec().equals(spec)) renamed.add(spec);
                changed++;
            }
        }
        // Check the final labels so swapping the labels of two draft SKUs is permitted.
        for (String spec : renamed) {
            if (mapper.countSpec(shop, product.id(), spec) > 1) throw Fault.conflict("CATALOG_DUPLICATE_SPEC");
        }
        return changed;
    }

    private void insertVariants(long shop, long product, List<VariantEdit> additions) {
        for (var edit : additions) {
            if (mapper.countSpec(shop, product, edit.spec()) != 0) throw Fault.conflict("CATALOG_DUPLICATE_SPEC");
            var variant = new CatalogEditMapper.Variant(ids.next(), edit.spec(), edit.saleCents(), edit.listCents(), false);
            if (mapper.insertDraftVariant(shop, product, variant) != 1) throw Fault.unavailable();
        }
    }

    private static List<VariantEdit> normalizedVariants(List<VariantEdit> variants) {
        if (variants.size() > PAGE_SIZE) throw Fault.bad("INVALID_INPUT");
        var used = new HashSet<Long>();
        return variants.stream().map(v -> {
            if (v.id() != null && !used.add(v.id())) throw Fault.bad("DUPLICATE_SKU");
            CatalogInput.validatePrices(v.saleCents(), v.listCents());
            String spec = v.id() != null && v.spec() == null ? null : CatalogInput.text(v.spec(), 128, false);
            return new VariantEdit(v.id(), spec, v.saleCents(), v.listCents());
        }).toList();
    }

    private static Saved saved(Product product, long version) {
        return new Saved(Long.toString(product.id()), Long.toString(version));
    }
}
