package dev.devmall.runtime.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.devmall.runtime.dto.MessageInput;
import java.util.List;

public interface MessageService {
    record Entry(String id,String shopId,String customerId,String sender,String text,String productId,long sentAt) {}
    record Thread(String id,String name,List<Entry> messages) {}
    record AfterSaleLink(String orderId, String caseId, OrderAfterSaleService.Status status) {}
    record ArrivalLink(String productId, String skuId) {}
    record Notice(String id, String title, String content, boolean read, long createdAt,
                  @JsonInclude(JsonInclude.Include.NON_NULL) AfterSaleLink afterSale,
                  @JsonInclude(JsonInclude.Include.NON_NULL) ArrivalLink arrival) {}

    List<Entry> buyer(long user,long shop);
    List<Entry> buyerSend(long user,long shop,MessageInput in);
    List<Thread> merchant(long merchant);
    List<Thread> merchantSend(long merchant,long id,MessageInput in);
    List<Thread> support();
    List<Thread> supportSend(long user,long id,MessageInput in);
    List<Notice> notices(long user, boolean customer);
    void read(long user, boolean customer, String id);
    List<String> favorites(long user);
    void favorite(long user,long product,boolean add);
}
