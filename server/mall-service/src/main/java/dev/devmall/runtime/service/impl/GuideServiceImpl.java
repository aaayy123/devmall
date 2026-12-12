package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.GuideMapper;
import dev.devmall.runtime.mapper.MessageMapper;
import dev.devmall.runtime.service.GuideService;
import dev.devmall.runtime.service.StorePolicy;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class GuideServiceImpl implements GuideService {
    private final GuideMapper guides;
    private final MessageMapper messages;
    private final StorePolicy store;
    private final Ids ids;
    private final TransactionTemplate tx;

    public GuideServiceImpl(GuideMapper guides, MessageMapper messages, StorePolicy store,
                            Ids ids, @Qualifier("aiTx") TransactionTemplate tx) {
        this.guides = guides;
        this.messages = messages;
        this.store = store;
        this.ids = ids;
        this.tx = tx;
    }

    private List<Guide> active(long shop) {
        return guides.published(shop).stream().map(row -> new Guide(row.topic(), row.title(), row.body(),
            row.version(), row.created().getTime(), Long.toString(row.document()))).toList();
    }

    @Override
    public List<Guide> published() { return active(store.requiredShop()); }

    private Editor snapshot(long shop, String topic) {
        var history = guides.history(shop, topic).stream().map(row -> new Revision(row.version(), row.title(),
            row.body(), row.action(), row.created().getTime(), Long.toString(row.actor()))).toList();
        return new Editor(topic, history, active(shop).stream().filter(g -> g.topic().equals(topic)).findFirst().orElse(null));
    }

    @Override
    public Editor editor(String topic) {
        if (!GuideTopics.ALL.contains(topic)) throw Fault.missing();
        long shop = store.requiredShop();
        return tx.execute(s -> snapshot(shop, topic));
    }

    static String clean(String value, int limit) {
        if (value == null || value.isBlank() || value.length() > limit ||
            value.codePoints().anyMatch(c -> Character.isISOControl(c) && (limit == 64 || c != 10)))
            throw Fault.bad("INVALID_GUIDE");
        return value.strip();
    }

    @Override
    public Editor save(long actor, String topic, long version, String action, String title, String body) {
        if (!GuideTopics.ALL.contains(topic) || version < 0 ||
            !Set.of("DRAFT", "PUBLISH", "WITHDRAW").contains(action)) throw Fault.bad("INVALID_GUIDE");
        boolean drafting = "DRAFT".equals(action);
        if (!drafting && (title != null || body != null)) throw Fault.bad("INVALID_GUIDE");
        long shop = store.requiredShop();
        return tx.execute(status -> {
            if (drafting && version == 0) guides.ensure(shop, ids.next(), topic);
            var doc = guides.lock(shop, topic).orElseThrow(() -> Fault.conflict("GUIDE_CHANGED"));
            var history = guides.history(shop, topic);
            var last = history.isEmpty() ? null : history.getFirst();
            String headline = drafting ? clean(title, 64) : last == null ? "" : last.title();
            String content = drafting ? clean(body, 480) : last == null ? "" : last.body();
            if (doc.version() != version) {
                // A lost response may be retried, but cannot reapply an action to a later revision.
                if (last != null && doc.version() == version + 1 && last.actor() == actor && last.action().equals(action)
                        && last.title().equals(headline) && last.body().equals(content)) return snapshot(shop, topic);
                throw Fault.conflict("GUIDE_CHANGED");
            }
            Long published = doc.published();
            if (action.equals("PUBLISH")) {
                if (last == null || !last.action().equals("DRAFT")) throw Fault.conflict("GUIDE_CHANGED");
                published = version + 1;
            } else if (action.equals("WITHDRAW")) {
                if (published == null) throw Fault.conflict("GUIDE_CHANGED");
                published = null;
            }
            var change = new GuideMapper.Save(shop, doc.id(), actor, version + 1, action, headline, content,
                published, Secrets.digest(headline + "\n" + content));
            if (guides.append(change) != 1 || guides.advance(change) != 1) throw Fault.unavailable();
            return snapshot(shop, topic);
        });
    }

    @Override
    public List<Feedback> feedback(int days) {
        if (days != 7 && days != 30) throw Fault.bad("INVALID_INPUT");
        return guides.feedback(store.requiredShop(), days).stream()
            .map(row -> new Feedback(row.rating(), row.reason(), row.total())).toList();
    }

    @Override
    public Draft suggest(long conversation) {
        long shop = store.requiredShop();
        var link = messages.supportLink(shop, conversation).orElseThrow(Fault::missing);
        var entries = messages.entries(link.id(), null);
        if (entries.isEmpty() || entries.getFirst().sender() != link.user()) throw Fault.conflict("CHAT_ALREADY_ANSWERED");
        var entry = entries.getFirst();
        String topic = GuideTopics.classify(entry.text());
        var guide = topic == null ? null : active(shop).stream().filter(g -> g.topic().equals(topic)).findFirst().orElse(null);
        String text = guide == null ? "您好，请补充需要核对的商品规格或订单号，我来帮您确认。请勿发送密码或验证码。"
            : "您好，" + guide.body();
        return new Draft(entry.id(), text, guide);
    }
}
