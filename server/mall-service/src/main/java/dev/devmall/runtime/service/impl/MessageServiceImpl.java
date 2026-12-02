package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.MessageService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.dto.MessageInput;
import dev.devmall.runtime.mapper.FavoriteMapper;
import dev.devmall.runtime.mapper.MessageMapper;
import dev.devmall.runtime.mapper.MessageMapper.Link;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MessageServiceImpl implements MessageService {

    private final MessageMapper messages;
    private final FavoriteMapper favorites;
    private final TransactionTemplate transactions;
    private final Ids ids;
    private final CatalogService catalog;
    private final StorePolicy policy;

    public MessageServiceImpl(MessageMapper messages, FavoriteMapper favorites, @Qualifier("messageTx") TransactionTemplate transactions,
                          Ids ids,CatalogService catalog,StorePolicy policy){
        this.messages=messages;this.favorites=favorites;this.transactions=transactions;
        this.ids=ids;this.catalog=catalog;this.policy=policy;
    }

    private List<Entry> entries(Link link,Long receiver){
        return messages.entries(link.id(),receiver).reversed().stream().map(row->new Entry(row.id(),
            Long.toString(link.shop()),Long.toString(link.user()),row.sender()==link.user()?"customer":"merchant",
            row.text(),row.product(),row.sentAt().getTime())).toList();
    }

    @Override
    public List<Entry> buyer(long user,long shop){
        policy.requirePublic(shop);
        if(policy.legacy()) catalog.owner(shop);
        return messages.buyerLink(user,shop).map(link->entries(link,user)).orElseGet(List::of);
    }

    @Override
    public List<Entry> buyerSend(long user,long shop,MessageInput in){
        policy.requirePublic(shop);
        Long merchant=policy.legacy()?catalog.owner(shop):null;
        var product=product(in.productId(),shop);
        transactions.execute(status->{
            messages.createLink(ids.next(),user,shop);
            var link=messages.lockBuyerLink(user,shop).orElseThrow(Fault::missing);
            messages.activateMember(link.id(),user);
            if(merchant!=null) messages.activateMember(link.id(),merchant);
            insert(link,user,in,product);
            return null;
        });
        return buyer(user,shop);
    }

    private Long product(String id,long shop){
        if(id==null) return null;
        var product=Ids.read(id);
        if(catalog.variants(product).stream().noneMatch(p->p.shopId().equals(Long.toString(shop)))) throw Fault.missing();
        return product;
    }

    private List<Link> merchantLinks(long merchant,Long id){
        var shops=catalog.shops(merchant);
        return shops.isEmpty()?List.of():messages.merchantLinks(merchant,shops,id);
    }

    private Thread thread(Link link,Long reader){
        String customer=Long.toString(link.user());
        return new Thread(Long.toString(link.id()),"顾客 · "+customer.substring(Math.max(0,customer.length()-5)),entries(link,reader));
    }

    @Override
    public List<Thread> merchant(long merchant){
        return merchantLinks(merchant,null).stream().map(t->thread(t,merchant)).toList();
    }

    @Override
    public List<Thread> merchantSend(long merchant,long id,MessageInput in){
        var link=merchantLinks(merchant,id).stream().findFirst().orElseThrow(Fault::missing);
        var product=product(in.productId(),link.shop());
        transactions.execute(status->{insert(link,merchant,in,product);return null;});
        return merchant(merchant);
    }

    @Override
    public List<Thread> support(){
        return messages.supportLinks(policy.requiredShop()).stream().map(t->thread(t,null)).toList();
    }

    @Override
    public List<Thread> supportSend(long user,long id,MessageInput in){
        var link=messages.supportLink(policy.requiredShop(),id).orElseThrow(Fault::missing);
        var product=product(in.productId(),link.shop());
        transactions.execute(status->{
            messages.activateMember(id,user);
            insert(link,user,in,product);
            return null;
        });
        return support();
    }

    private void insert(Link link,long sender,MessageInput in,Long product){
        var text=in.text().strip();
        if(text.isEmpty()||text.codePoints().anyMatch(c->Character.isISOControl(c) && c!=10 && c!=9))
            throw Fault.bad("INVALID_MESSAGE");
        if(!messages.hasMember(link.id(),sender)) throw Fault.missing();
        messages.insertMessage(ids.next(),link.id(),sender,in.requestId(),product==null?1:3,text,product);
        var saved=messages.savedMessage(link.id(),sender,in.requestId()).orElseThrow(Fault::unavailable);
        messages.changeLastMessage(link.id(),saved);
    }

    @Override
    public List<Notice> notices(long user){
        return messages.notices(user).stream().map(r->new Notice(r.id(),r.title(),r.content(),r.read(),r.createdAt().getTime())).toList();
    }

    @Override
    public void read(long user,long id){
        if(messages.read(user,id)!=1) throw Fault.missing();
    }

    @Override
    public List<String> favorites(long user){return favorites.list(user);}
    @Override
    public void favorite(long user,long product,boolean add){
        if(add){
            catalog.variants(product);
            favorites.insert(ids.next(),user,product);
        }else favorites.delete(user,product);
    }
}
