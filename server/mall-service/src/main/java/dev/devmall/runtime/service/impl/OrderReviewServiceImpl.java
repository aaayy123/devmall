package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.OrderReviewMapper;
import dev.devmall.runtime.mapper.OrderReviewMapper.Owner;
import dev.devmall.runtime.mapper.OrderReviewMapper.Row;
import dev.devmall.runtime.mapper.OrderReviewMapper.Visible;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.service.OrderReviewService;
import dev.devmall.runtime.service.StorePolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderReviewServiceImpl implements OrderReviewService {
    private static final int PAGE_SIZE = 20;
    private final OrderReviewMapper reviews;
    private final ProductMapper products;
    private final StorePolicy policy;
    private final Ids ids;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;

    public OrderReviewServiceImpl(OrderReviewMapper reviews, ProductMapper products, StorePolicy policy, Ids ids,
            @Qualifier("orderTx") TransactionTemplate writes, @Qualifier("orderReadTx") TransactionTemplate reads) {
        this.reviews = reviews;
        this.products = products;
        this.policy = policy;
        this.ids = ids;
        this.writes = writes;
        this.reads = reads;
    }

    private long shop() {
        if (policy.legacy()) throw Fault.missing();
        return policy.requiredShop();
    }

    private void requireCompleted(Owner owner, boolean lock) {
        var eligible = reviews.eligible(owner, (int) (owner.order() & 7), lock).orElseThrow(Fault::missing);
        if (!eligible) throw Fault.conflict("ORDER_REVIEW_INELIGIBLE");
    }

    @Override
    public List<Review> mine(long user, long order) {
        var owner = new Owner(shop(), user, order);
        return reads.execute(tx -> {
            requireCompleted(owner, false);
            return reviews.mine(owner, null).stream().map(OrderReviewServiceImpl::view).toList();
        });
    }

    @Override
    public Review submit(long user, long order, long sku, int rating, String content) {
        checkRating(rating);
        var text = clean(content, MAX_CONTENT);
        var owner = new Owner(shop(), user, order);
        return writes.execute(tx -> {
            // One SKU per order line. Lock the owning order before the first snapshot read so
            // concurrent retries observe the same immutable review, even after moderation.
            requireCompleted(owner, true);
            var prior = reviews.mine(owner, sku);
            if (!prior.isEmpty()) {
                var review = prior.getFirst();
                if (review.rating() != rating || !review.content().equals(text)) throw Fault.conflict("ORDER_REVIEW_EXISTS");
                return view(review);
            }
            if (reviews.submit(owner, (int) (order & 7), sku, ids.next(), rating, text) != 1) throw Fault.missing();
            return reviews.mine(owner, sku).stream().findFirst().map(OrderReviewServiceImpl::view)
                .orElseThrow(Fault::unavailable);
        });
    }

    @Override
    public Queue queue(Status status, Long order, Long before) {
        var rows = reviews.queue(shop(), status, order, before, PAGE_SIZE + 1);
        var items = rows.stream().limit(PAGE_SIZE).map(OrderReviewServiceImpl::view).toList();
        return new Queue(items, rows.size() > PAGE_SIZE ? items.getLast().id() : null);
    }

    @Override
    public Review decide(long actor, long id, boolean approved, String note) {
        long shop = shop();
        var verdict = approved ? Status.APPROVED : Status.REJECTED;
        var text = approved && (note == null || note.isBlank()) ? null : clean(note, MAX_NOTE);
        try {
            // The decision is append-only. Its primary key arbitrates concurrent moderators.
            if (reviews.decide(shop, id, actor, verdict, text) != 1) throw Fault.missing();
        } catch (DuplicateKeyException existingDecision) {
            // Compare the winning decision below, without mutating its actor or timestamp.
        }
        var saved = reviews.find(shop, id).orElseThrow(Fault::missing);
        if (saved.status() != verdict || !Objects.equals(saved.note(), text)) {
            throw Fault.conflict("ORDER_REVIEW_DECIDED");
        }
        return view(saved);
    }

    @Override
    public PublicPage published(long product, Long sku, Integer rating, Long before) {
        if (rating != null) checkRating(rating);
        long shop = shop();
        var visible = products.variants(product, shop).stream().map(row -> Ids.read(row.skuId()))
            .filter(id -> sku == null || sku.equals(id)).toList();
        if (visible.isEmpty()) throw Fault.missing();
        var scope = new Visible(shop, product, visible);
        // Counts and page share one repeatable-read snapshot. Stars narrow the list, not its distribution.
        return reads.execute(tx -> {
            var counts = new long[5];
            long total = 0;
            long sum = 0;
            for (var group : reviews.counts(scope)) {
                counts[group.rating() - 1] = group.count();
                total += group.count();
                sum += group.rating() * group.count();
            }
            var average = total == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
            var rows = reviews.published(scope, rating, before, PAGE_SIZE + 1);
            var items = rows.stream().limit(PAGE_SIZE).map(row -> new Published(Long.toString(row.id()),
                Long.toString(row.sku()), row.spec(), row.rating(), row.content(), row.created().getTime())).toList();
            return new PublicPage(items, rows.size() > PAGE_SIZE ? items.getLast().id() : null,
                total, average, Arrays.stream(counts).boxed().toList());
        });
    }

    private static Review view(Row row) {
        return new Review(Long.toString(row.id()), Long.toString(row.order()), Long.toString(row.product()),
            Long.toString(row.sku()), row.name(), row.spec(), row.rating(), row.content(), row.created().getTime(),
            row.status(), row.note(), row.reviewed() == null ? null : row.reviewed().getTime());
    }

    private static void checkRating(int rating) {
        if (rating < 1 || rating > 5) throw Fault.bad("INVALID_REVIEW");
    }

    private static String clean(String raw, int limit) {
        if (raw == null) throw Fault.bad("INVALID_REVIEW");
        String text = Normalizer.normalize(raw.replace("\r\n", "\n"), Normalizer.Form.NFC).strip();
        if (text.length() > limit || text.codePoints().anyMatch(c -> (Character.isISOControl(c) && c != '\n')
                || Character.getType(c) == Character.SURROGATE) || text.codePoints().allMatch(c ->
                Character.isSpaceChar(c) || Character.isWhitespace(c) || Character.getType(c) == Character.FORMAT)) {
            throw Fault.bad("INVALID_REVIEW");
        }
        return text;
    }
}
