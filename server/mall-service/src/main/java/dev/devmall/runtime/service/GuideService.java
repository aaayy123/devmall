package dev.devmall.runtime.service;

import java.util.List;

public interface GuideService {
    record Guide(String topic, String title, String body, long version, long updatedAt, String documentId) {}
    record Revision(long version, String title, String body, String action, long updatedAt, String actorId) {}
    record Editor(String topic, List<Revision> history, Guide published) {}
    record Feedback(int rating, String reason, long total) {}
    record Draft(String messageId, String text, Guide source) {}

    List<Guide> published();
    Editor editor(String topic);
    Editor save(long actor, String topic, long version, String action, String title, String body);
    List<Feedback> feedback(int days);
    Draft suggest(long conversation);
}
