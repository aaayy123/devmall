package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.service.OrderPickingService;
import dev.devmall.runtime.service.OrderService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderPickingServiceImpl implements OrderPickingService {
    private static final int AWAITING_SHIPMENT = 20;
    private static final int PAID = 4;
    private final OrderService orders;
    private final TransactionTemplate reads;

    public OrderPickingServiceImpl(OrderService orders, @Qualifier("orderReadTx") TransactionTemplate reads) {
        this.orders = orders;
        this.reads = reads;
    }

    @Override
    public Preview preview(List<Long> orderIds) {
        if (orderIds.isEmpty() || orderIds.size() > LIMIT) throw Fault.bad("INVALID_INPUT");
        var distinct = new LinkedHashSet<>(orderIds);
        // Header and item snapshots for the entire selection share one read-only transaction.
        return Objects.requireNonNull(reads.execute(tx -> build(distinct, orderIds.size() - distinct.size())));
    }

    private Preview build(Set<Long> ids, int duplicates) {
        long checkedAt = System.currentTimeMillis();
        var totals = new TreeMap<String, Summary>();
        var packs = new ArrayList<Pack>();
        var excluded = new ArrayList<Excluded>();
        int totalQuantity = 0;
        for (long id : ids) {
            String orderId = Long.toString(id);
            OrderService.View order;
            try {
                // staffOrder scopes the header to the current self-operated shop before reading lines.
                order = orders.staffOrder(id);
            } catch (Fault missing) {
                if (missing.status != 404) throw missing;
                excluded.add(new Excluded(orderId, Reason.UNAVAILABLE));
                continue;
            }
            if (order.status() != AWAITING_SHIPMENT || order.phase() != PAID) {
                excluded.add(new Excluded(orderId, Reason.STATUS_CHANGED));
                continue;
            }
            if (!validItems(order.items())) {
                excluded.add(new Excluded(orderId, Reason.INVALID_ITEMS));
                continue;
            }
            var lines = new ArrayList<Line>();
            int quantity = 0;
            for (var item : order.items()) {
                lines.add(new Line(item.skuId(), item.name(), item.spec(), item.quantity()));
                quantity += item.quantity();
                totals.merge(item.skuId(), new Summary(item.skuId(), item.name(), item.spec(), item.quantity(), 1),
                    (before, added) -> new Summary(before.skuId(), before.name(), before.spec(),
                        before.quantity() + added.quantity(), before.orderCount() + 1));
            }
            packs.add(new Pack(orderId, List.copyOf(lines), quantity));
            totalQuantity += quantity;
        }
        return new Preview(List.copyOf(totals.values()), List.copyOf(packs), List.copyOf(excluded),
            totalQuantity, duplicates, checkedAt);
    }

    private boolean validItems(List<OrderService.Item> items) {
        // Match the order submission contract and never release a partial packing list for a malformed order.
        if (items.isEmpty() || items.size() > 30) return false;
        var skus = new HashSet<String>();
        for (var item : items) {
            if (item.quantity() < 1 || item.quantity() > 99 || !skus.add(item.skuId())) return false;
        }
        return true;
    }
}
