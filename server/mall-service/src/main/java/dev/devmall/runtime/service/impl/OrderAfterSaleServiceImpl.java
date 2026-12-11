package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.OrderAfterSaleMapper;
import dev.devmall.runtime.mapper.OrderAfterSaleMapper.Row;
import dev.devmall.runtime.mapper.OrderAfterSaleMapper.Scope;
import dev.devmall.runtime.service.OrderAfterSaleService;
import dev.devmall.runtime.service.StorePolicy;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderAfterSaleServiceImpl implements OrderAfterSaleService {
    private static final int PAGE_SIZE = 20;

    private final OrderAfterSaleMapper mapper;
    private final StorePolicy policy;
    private final Ids ids;
    private final TransactionTemplate transactions;
    private final TransactionTemplate reads;

    public OrderAfterSaleServiceImpl(OrderAfterSaleMapper mapper, StorePolicy policy, Ids ids,
            @Qualifier("orderTx") TransactionTemplate transactions, @Qualifier("orderReadTx") TransactionTemplate reads) {
        this.mapper = mapper;
        this.policy = policy;
        this.ids = ids;
        this.transactions = transactions;
        this.reads = reads;
    }

    @Override
    public CustomerPage customerPage(long user, long order, Long before) {
        long shop = shop();
        var scope = new Scope(shop, user, order);
        return Objects.requireNonNull(reads.execute(tx -> {
            int state = orderStatus(shop, user, order, false);
            return new CustomerPage(page(scope, null, before), eligible(state) && !mapper.hasActive(scope));
        }));
    }

    @Override
    public Detail customerDetail(long user, long order, long id) {
        return detail(new Scope(shop(), user, order), id);
    }

    @Override
    public Item submit(long user, long order, String key, Reason reason, String description) {
        String clean = note(description);
        byte[] requestKey = Secrets.digest(key);
        long shop = shop();
        var scope = new Scope(shop, user, order);
        return Objects.requireNonNull(transactions.execute(tx -> {
            // The order lock serializes applications for this order with each other and with its lifecycle.
            int state = orderStatus(shop, user, order, true);
            var replay = mapper.replay(scope, requestKey);
            if (replay.isPresent()) {
                var previous = replay.get();
                if (previous.reason() != reason || !previous.description().equals(clean)) {
                    throw Fault.conflict("AFTER_SALE_REQUEST_CONFLICT");
                }
                return item(previous);
            }
            if (!eligible(state)) throw Fault.conflict("AFTER_SALE_ORDER_INELIGIBLE");
            if (mapper.hasActive(scope)) throw Fault.conflict("AFTER_SALE_ALREADY_ACTIVE");
            long id = ids.next();
            var submission = new OrderAfterSaleMapper.Submission(id, user, shop, order, requestKey, reason, clean);
            if (mapper.submit(submission) != 1 || mapper.record(id, Status.PENDING, user) != 1) throw Fault.unavailable();
            return mapper.read(scope, id).map(OrderAfterSaleServiceImpl::item).orElseThrow(Fault::unavailable);
        }));
    }

    @Override
    public Item withdraw(long user, long order, long id) {
        return conclude(new Scope(shop(), user, order), id, user, Status.WITHDRAWN, null);
    }

    @Override
    public Page staffPage(Status status, Long order, Long before) {
        return page(new Scope(shop(), null, order), status, before);
    }

    @Override
    public Detail staffDetail(long id) {
        return detail(new Scope(shop(), null, null), id);
    }

    @Override
    public Item review(long actor, long id, boolean approved, String explanation) {
        var state = approved ? Status.APPROVED : Status.REJECTED;
        return conclude(new Scope(shop(), null, null), id, actor, state, note(explanation));
    }

    @Override
    public Item complete(long actor, long id, String explanation) {
        var scope = new Scope(shop(), null, null);
        String clean = note(explanation);
        return Objects.requireNonNull(transactions.execute(tx -> {
            var current = lockCase(scope, id);
            if (current.status() == Status.COMPLETED && clean.equals(current.completionNote())) return item(current);
            if (current.status() != Status.APPROVED) throw Fault.conflict("AFTER_SALE_STATE_CHANGED");
            if (mapper.complete(id, actor, clean) != 1) throw Fault.unavailable();
            return mapper.read(scope, id).map(OrderAfterSaleServiceImpl::item).orElseThrow(Fault::unavailable);
        }));
    }

    private Item conclude(Scope scope, long id, long actor, Status state, String note) {
        return Objects.requireNonNull(transactions.execute(tx -> {
            var current = lockCase(scope, id);
            boolean replay = current.status() == state || (current.status() == Status.COMPLETED && state == Status.APPROVED);
            if (replay && Objects.equals(current.reviewNote(), note)) return item(current);
            if (current.status() != Status.PENDING) throw Fault.conflict("AFTER_SALE_STATE_CHANGED");
            if (mapper.conclude(scope, id, state, note) != 1 || mapper.record(id, state, actor) != 1) throw Fault.unavailable();
            return mapper.read(scope, id).map(OrderAfterSaleServiceImpl::item).orElseThrow(Fault::unavailable);
        }));
    }

    private Row lockCase(Scope scope, long id) {
        mapper.lockCase(scope, id).orElseThrow(Fault::missing);
        return mapper.read(scope, id).orElseThrow(Fault::missing);
    }

    private Detail detail(Scope scope, long id) {
        return Objects.requireNonNull(reads.execute(tx -> {
            var current = mapper.read(scope, id).orElseThrow(Fault::missing);
            var timeline = new ArrayList<Step>();
            for (var row : mapper.timeline(scope, id)) timeline.add(new Step(row.status(), row.time().getTime()));
            if (current.status() == Status.COMPLETED) timeline.add(new Step(Status.COMPLETED, current.updatedAt().getTime()));
            return new Detail(item(current), List.copyOf(timeline));
        }));
    }

    private Page page(Scope scope, Status state, Long before) {
        var rows = mapper.page(scope, state, before, PAGE_SIZE + 1);
        var items = rows.stream().limit(PAGE_SIZE).map(OrderAfterSaleServiceImpl::item).toList();
        return new Page(items, rows.size() > PAGE_SIZE ? items.getLast().id() : null);
    }

    private long shop() {
        if (policy.legacy()) throw Fault.missing();
        return policy.requiredShop();
    }

    private int orderStatus(long shop, long user, long order, boolean lock) {
        return mapper.orderStatus(shop, user, order, (int) (order & 7), lock).orElseThrow(Fault::missing);
    }

    private static boolean eligible(int state) {
        return state == 20 || state == 30 || state == 50;
    }

    private static Item item(Row row) {
        return new Item(Long.toString(row.id()), Long.toString(row.order()), row.reason(), row.description(), row.status(),
            row.reviewNote(), row.completionNote(), row.createdAt().getTime(), row.updatedAt().getTime());
    }

    private static String note(String input) {
        if (input == null) throw Fault.bad("INVALID_INPUT");
        String text = Normalizer.normalize(input.replace("\r\n", "\n"), Normalizer.Form.NFC).strip();
        if (text.length() > MAX_DESCRIPTION || text.codePoints().anyMatch(c -> (Character.isISOControl(c) && c != '\n')
                || Character.getType(c) == Character.SURROGATE) || text.codePoints().allMatch(c ->
                Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT)) {
            throw Fault.bad("INVALID_INPUT");
        }
        return text;
    }
}
