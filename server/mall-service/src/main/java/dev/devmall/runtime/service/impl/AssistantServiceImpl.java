package dev.devmall.runtime.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.devmall.runtime.common.*;
import dev.devmall.runtime.mapper.*;
import dev.devmall.runtime.service.*;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AssistantServiceImpl implements AssistantService {
    private static final int DAILY_LIMIT = 50;
    private static final Pattern PRICE = Pattern.compile("(?:预算|不超过|最多|上限|¥|￥)\\s*(\\d{1,8}(?:\\.\\d{1,2})?)|(\\d{1,8}(?:\\.\\d{1,2})?)\\s*(?:元|块|以内|以下)");
    private final AssistantMapper chats;
    private final ProductMapper products;
    private final StockMapper stock;
    private final StorePolicy store;
    private final OrderService orders;
    private final CartService cart;
    private final TransactionTemplate tx;
    private final Secrets secrets;
    private final Ids ids;
    private final ObjectMapper json;
    private final ShoppingModel model;
    private final GuideService guides;

    public AssistantServiceImpl(AssistantMapper chats, ProductMapper products, StockMapper stock, StorePolicy store,
            OrderService orders, CartService cart, @Qualifier("aiTx") TransactionTemplate tx,
            Secrets secrets, Ids ids, ObjectMapper json, ShoppingModel model, GuideService guides) {
        this.chats = chats;
        this.products = products;
        this.stock = stock;
        this.store = store;
        this.orders = orders;
        this.cart = cart;
        this.tx = tx;
        this.secrets = secrets;
        this.ids = ids;
        this.json = json;
        this.model = model;
        this.guides = guides;
    }

    private Turn decode(long user, AssistantMapper.Turn row) {
        try {
            var question = secrets.decrypt(user, "question:" + row.id(), row.question());
            var answer = secrets.decrypt(user, "answer:" + row.id(), row.answer());
            return new Turn(Long.toString(row.id()), question, json.readValue(answer, Answer.class),
                row.rating(), row.reason(), row.time().getTime());
        } catch (JsonProcessingException e) {
            throw Fault.unavailable();
        }
    }

    private static Turn current(Turn turn, List<GuideService.Guide> published) {
        var ref = turn.answer().citation();
        if (ref == null || published.stream().anyMatch(g -> g.documentId().equals(ref.documentId())
                && g.version() == ref.version())) return turn;
        var expired = new Answer("这份说明已更新或撤下，请重新提问或联系人工客服。", List.of(), "历史说明已失效");
        return new Turn(turn.id(), turn.question(), expired, turn.rating(), turn.reason(), turn.createdAt());
    }

    public History history(long user, Long before) {
        var rows = chats.recent(user, before);
        var items = rows.stream().limit(20).map(row -> decode(user, row)).toList();
        var published = items.stream().anyMatch(t -> t.answer().citation() != null) ? guides.published() : List.<GuideService.Guide>of();
        return new History(items.reversed().stream().map(t -> current(t, published)).toList(),
            rows.size() > 20 ? items.getLast().id() : null,
            Math.max(0, DAILY_LIMIT - chats.used(user)), model.enabled() && chats.tokenBalance(user) >= ShoppingModel.MAX_TOKENS);
    }

    private long lockedSession(long user) {
        chats.ensureSession(user, ids.next());
        return chats.lockSession(user);
    }

    public void clear(long user, long latest) {
        tx.executeWithoutResult(status -> {
            long session = lockedSession(user);
            var current = chats.latest(user, session);
            if (current.isEmpty()) return;
            if (current.get() != latest) throw Fault.conflict("ASSISTANT_CHANGED");
            chats.clearFeedback(user, session);
            // Retain only metering metadata and request keys to prevent a retry resurrecting a cleared turn.
            chats.eraseMessages(user, session);
        });
    }

    public void rate(long user, long message, int rating, String reason) {
        if (reason != null && (rating != 2 || !Set.of("MISMATCH","OUTDATED","NO_SOURCE","OTHER").contains(reason)))
            throw Fault.bad("INVALID_INPUT");
        long shop = store.requiredShop();
        tx.executeWithoutResult(status -> {
            lockedSession(user);
            if (!chats.ownsAnswer(user, message)) throw Fault.missing();
            chats.rate(ids.next(), user, message, rating, reason, shop);
        });
    }

    public Result ask(long user, String key, String question, boolean useModel, Long refineAnswerId) {
        if (!key.matches("[a-zA-Z0-9_-]{16,80}")) throw Fault.bad("INVALID_REQUEST_META");
        var request = Secrets.digest(user + ":" + key);
        var scope = refineAnswerId == null ? "" : "refine/" + refineAnswerId + "/";
        var hash = Secrets.digest(secrets.privateKey(scope + user + ":" + useModel + ":" + question));
        var start = System.nanoTime();
        return tx.execute(status -> {
            long session = lockedSession(user);
            var prior = chats.replay(user, request);
            if (prior.isPresent()) {
                if (prior.get().requestHash() == null) throw new Fault(410, "ASSISTANT_REMOVED");
                if (!MessageDigest.isEqual(hash, prior.get().requestHash())) throw Fault.conflict("ASSISTANT_CONFLICT");
                var existing = decode(user, prior.get());
                return new Result(existing.answer().citation() == null ? existing : current(existing, guides.published()),
                    DAILY_LIMIT - chats.used(user));
            }
            if (chats.used(user) >= DAILY_LIMIT) throw new Fault(429, "ASSISTANT_QUOTA");
            var text = question.strip();
            var safe = redact(text);
            var usage = refineAnswerId == null && useModel && model.enabled() && canAskModel(text)
                && chats.tokenBalance(user) >= ShoppingModel.MAX_TOKENS
                ? model.extract(text) : ShoppingModel.Usage.local();
            var answer = refineAnswerId == null ? answer(user, text, usage) : refine(user, refineAnswerId, text);
            long questionId = ids.next();
            long id = ids.next();
            try {
                chats.save(new AssistantMapper.Pair(user, session, questionId, id, request, hash,
                    secrets.encrypt(user, "question:" + id, safe),
                    secrets.encrypt(user, "answer:" + id, json.writeValueAsString(answer)), usage.input(), usage.output()));
            } catch (JsonProcessingException e) {
                throw Fault.unavailable();
            }
            chats.charge(user, usage.input() + usage.output());
            chats.log(new AssistantMapper.Log(ids.next(), user, session, usage.model(), usage.input(), usage.output(),
                (System.nanoTime() - start) / 1_000_000, usage.status(), HexFormat.of().formatHex(request)));
            return new Result(decode(user, chats.replay(user, request).orElseThrow()), DAILY_LIMIT - chats.used(user));
        });
    }

    private static final Pattern ACCOUNT = Pattern.compile("订单|物流|快递|发货|售后|退款|支付|收货|退货|运单");
    private static final Pattern PRIVATE = Pattern.compile("地址|密码|验证码|身份证|收件人|电话|邮箱|手机号码|银行卡|微信|账号|住址|街道|小区|门牌|姓名|[路街巷弄]\\d");
    private static final Pattern IDENTIFIER = Pattern.compile("\\S+@\\S+|(?:\\p{Nd}[-\\s()]*){6,}");

    static String redact(String text) {
        return PRIVATE.matcher(text).find() ? "隐私问题已隐藏" : IDENTIFIER.matcher(text).replaceAll("〔已隐藏〕");
    }

    static boolean canAskModel(String text) {
        return !text.contains("购物车") && !ACCOUNT.matcher(text).find() && GuideTopics.classify(text) == null && text.equals(redact(text))
            && text.matches("[\\p{IsHan}a-zA-Z0-9 ¥￥，,。.?？!！]{1,120}")
            && text.matches(".*(买|选|推荐|预算|想要|适合|找|商品|元|以内|多少钱).*");
    }

    private Answer answer(long user, String text, ShoppingModel.Usage usage) {
        String topic = GuideTopics.classify(text);
        if (topic != null) {
            return guides.published().stream().filter(g -> topic.equals(g.topic())).findFirst()
                .map(g -> new Answer(g.body(), List.of(), "店铺公开说明", null,
                    new Citation(g.topic(), g.title(), g.version(), g.updatedAt(), g.documentId())))
                .orElseGet(() -> new Answer("店铺尚未发布这项说明。请联系人工客服确认。", List.of(), "暂无公开说明"));
        }
        if (text.contains("购物车")) {
            var lines = cart.lines(user);
            long blocked = lines.stream().filter(line -> !line.available()).count();
            var subtotal = lines.stream().filter(line -> line.checked() && line.available())
                .map(line -> BigDecimal.valueOf(line.priceCents(), 2).multiply(BigDecimal.valueOf(line.quantity())))
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            var detail = lines.isEmpty() ? "购物车还是空的。" : "购物车有 " + lines.size() + " 个规格，其中 " + blocked
                + " 个库存不足或已下架。已勾选且可购买的商品合计 ¥" + subtotal + "，未计优惠。";
            return new Answer(detail, List.of(new Card("cart", null, null, "查看购物车", "核对数量和勾选状态")), "购物车");
        }
        if (ACCOUNT.matcher(text).find()) {
            var number = Pattern.compile("\\d{12,19}").matcher(text);
            var recent = number.find() ? List.of(orders.owned(user, Ids.read(number.group())))
                : orders.page("customer", user, null, 4, null).items();
            var cards = recent.stream().map(order -> new Card("order-detail", order.id(), null,
                "订单尾号 " + order.id().substring(Math.max(0, order.id().length() - 4)),
                switch (order.status()) {
                    case 10 -> "待支付";
                    case 20 -> "待发货";
                    case 30 -> "已发货 · 查看运单";
                    case 50 -> "已完成";
                    case 60 -> "已关闭";
                    default -> "查看最新进度";
                })).toList();
            return new Answer(cards.isEmpty() ? "还没有订单。" : "打开对应订单可查看物流和售后进度。", cards, "我的订单");
        }
        var price = PRICE.matcher(text);
        Long budget = null;
        if (price.find()) budget = new BigDecimal(price.group(1) == null ? price.group(2) : price.group(1)).movePointRight(2).longValueExact();
        String keyword = price.replaceAll("").replaceAll("推荐|帮我|找找|找|想买|想要|我要|看看|预算|以内|以下|商品|有货|元|有什么|哪些|适合|的|[？?，,。！!\\s]", "");
        if (usage.keyword() != null) keyword = usage.keyword();
        if (keyword.length() > 80) return new Answer("请用商品名和预算查询，例如 100 元以内的保温杯。", List.of(), "商品目录");
        String note = usage.keyword() == null ? "" : "按「" + keyword + "」搜索。";
        if (usage.status() != 1) note = "模型暂未返回有效关键词，已使用商城搜索。";
        return search(keyword, budget, note, usage.keyword() == null ? "商城现货" : "AI 选词 · 商城现货",
            text.equals(redact(text)));
    }

    private Answer refine(long user, long id, String text) {
        var turn = decode(user, chats.findAnswer(user, id).orElseThrow(Fault::missing));
        var prior = turn.answer().search();
        if (prior == null || !text.matches("预算[0-9]{1,8}(?:\\.[0-9]{1,2})?元")) throw Fault.bad("ASSISTANT_BUDGET");
        long budget = new BigDecimal(text.substring(2, text.length() - 1)).movePointRight(2).longValueExact();
        String label = prior.keyword().isEmpty() ? "全部商品" : "「" + prior.keyword() + "」";
        return search(prior.keyword(), budget, "继续查找" + label + "。", "调整预算 · 商城现货", true);
    }

    private Answer search(String keyword, Long budget, String note, String source, boolean reusable) {
        var options = products.shoppingOptions(store.requiredShop(), keyword);
        var available = stock.availableQuantities(options.stream().map(row -> Ids.read(row.skuId())).toList()).stream()
            .filter(row -> row.available() > 0).map(StockMapper.Quantity::sku).collect(Collectors.toSet());
        var inStock = options.stream().filter(row -> available.contains(Ids.read(row.skuId()))).toList();
        var cards = inStock.stream().filter(row -> budget == null || row.salePrice() <= budget).limit(5)
            .map(row -> new Card("product-detail", row.id(), row.skuId(), row.name(),
                row.spec() + " · ¥" + BigDecimal.valueOf(row.salePrice(), 2))).toList();
        if (budget != null) note += "预算上限 ¥" + BigDecimal.valueOf(budget, 2) + "。";
        Long next = null;
        if (inStock.isEmpty()) {
            note += options.size() == 60 ? "价格最低的 60 个匹配规格里暂无现货。试试换个关键词。"
                : "这次没有找到匹配的现货。试试缩短关键词。";
        } else if (cards.isEmpty()) {
            next = inStock.getFirst().salePrice();
            note += "预算内暂无现货。当前最低现货价 ¥" + BigDecimal.valueOf(next, 2)
                + "，还差 ¥" + BigDecimal.valueOf(next - budget, 2) + "。";
            if (next > 9_999_999_999L) next = null;
        } else {
            note += "以下规格查询时有货，按价格从低到高排列。";
        }
        return new Answer(note, cards, source, reusable ? new Search(keyword, budget, next) : null, null);
    }
}
