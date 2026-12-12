package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.RecentViewMapper;
import dev.devmall.runtime.service.RecentViewService;
import dev.devmall.runtime.service.StorePolicy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RecentViewServiceImpl implements RecentViewService {
    private static final int LIMIT = 10;
    private final RecentViewMapper views;
    private final ProductMapper products;
    private final StorePolicy policy;
    private final TransactionTemplate transactions;

    public RecentViewServiceImpl(RecentViewMapper views, ProductMapper products, StorePolicy policy,
            @Qualifier("userTx") TransactionTemplate transactions) {
        this.views = views;
        this.products = products;
        this.policy = policy;
        this.transactions = transactions;
    }

    private History snapshot(long user, boolean enabled, boolean trim) {
        var rows = views.recent(user, trim ? LIMIT + 1 : LIMIT);
        // All writers lock the owner first, so a single visit can introduce at most one excess row.
        if (trim && rows.size() > LIMIT) {
            var oldest = rows.get(LIMIT);
            views.remove(user, oldest.productId(), oldest.skuId());
        }
        return new History(enabled, rows.stream().limit(LIMIT).map(row -> new Item(
            Long.toString(row.productId()), Long.toString(row.skuId()), row.viewedAt().getTime())).toList());
    }

    private void lock(long user) {
        if (views.lockOwner(user) == null) throw Fault.auth();
    }

    @Override
    public History list(long user) {
        return transactions.execute(tx -> snapshot(user, views.enabled(user), false));
    }

    @Override
    public History record(long user, long product, long sku) {
        // Validate against the public catalog outside the user transaction. Sold-out variants still qualify.
        products.bySku(sku, policy.publicShop()).filter(row -> row.id().equals(Long.toString(product))
            && row.skuId().equals(Long.toString(sku))).orElseThrow(Fault::missing);
        return transactions.execute(tx -> {
            lock(user);
            boolean enabled = views.enabled(user);
            if (enabled) views.touch(user, product, sku);
            return snapshot(user, enabled, enabled);
        });
    }

    private History change(long user, Runnable action) {
        return transactions.execute(tx -> {
            lock(user);
            action.run();
            return snapshot(user, views.enabled(user), false);
        });
    }

    @Override public History remove(long user, long product, long sku) {
        return change(user, () -> views.remove(user, product, sku));
    }
    @Override public History clear(long user) {
        return change(user, () -> views.clear(user));
    }
    @Override public History preference(long user, boolean enabled) {
        return change(user, () -> views.preference(user, enabled));
    }
}
