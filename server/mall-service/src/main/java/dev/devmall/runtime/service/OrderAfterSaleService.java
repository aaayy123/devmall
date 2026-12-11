package dev.devmall.runtime.service;

import java.util.List;

public interface OrderAfterSaleService {
    int MAX_DESCRIPTION = 500;
    enum Reason { QUALITY, DELIVERY, OTHER }
    enum Status { PENDING, APPROVED, REJECTED, WITHDRAWN, COMPLETED }

    record Item(String id, String orderId, Reason reason, String description, Status status, String reviewNote, String completionNote,
                long createdAt, long updatedAt) {}
    record Step(Status status, long time) {}
    record Detail(Item item, List<Step> timeline) {}
    record Page(List<Item> items, String nextCursor) {}
    record CustomerPage(Page claims, boolean canSubmit) {}

    CustomerPage customerPage(long user, long order, Long before);
    Detail customerDetail(long user, long order, long id);
    Item submit(long user, long order, String key, Reason reason, String description);
    Item withdraw(long user, long order, long id);
    Page staffPage(Status status, Long order, Long before);
    Detail staffDetail(long id);
    Item review(long actor, long id, boolean approved, String note);
    Item complete(long actor, long id, String note);
}
