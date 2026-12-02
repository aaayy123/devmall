package dev.devmall.runtime.service;

import dev.devmall.runtime.dto.MessageInput;
import java.util.List;

public interface MessageService {
    record Entry(String id,String shopId,String customerId,String sender,String text,String productId,long sentAt) {}
    record Thread(String id,String name,List<Entry> messages) {}
    record Notice(String id,String title,String content,boolean read,long createdAt) {}

    List<Entry> buyer(long user,long shop);
    List<Entry> buyerSend(long user,long shop,MessageInput in);
    List<Thread> merchant(long merchant);
    List<Thread> merchantSend(long merchant,long id,MessageInput in);
    List<Thread> support();
    List<Thread> supportSend(long user,long id,MessageInput in);
    List<Notice> notices(long user);
    void read(long user,long id);
    List<String> favorites(long user);
    void favorite(long user,long product,boolean add);
}
