package dev.devmall.runtime.service;

import java.util.List;

public interface AssistantService {
    record Card(String kind, String id, String skuId, String title, String detail) {}
    record Search(String keyword, Long budgetCents, Long nextBudgetCents) {}
    record Answer(String text, List<Card> cards, String source, Search search) {
        public Answer(String text, List<Card> cards, String source) { this(text, cards, source, null); }
    }
    record Turn(String id, String question, Answer answer, Integer rating, long createdAt) {}
    record History(List<Turn> items, String before, int remaining, boolean modelAvailable) {}
    record Result(Turn turn, int remaining) {}

    History history(long user, Long before);
    void clear(long user, long latest);
    Result ask(long user, String key, String question, boolean useModel, Long refineAnswerId);
    void rate(long user, long message, int rating);
}
