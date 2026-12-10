package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.CatalogDraftMapper;
import dev.devmall.runtime.service.CatalogDraftService;
import dev.devmall.runtime.service.StorePolicy;
import java.security.MessageDigest;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CatalogDraftServiceImpl implements CatalogDraftService {
    private final CatalogDraftMapper mapper;
    private final TransactionTemplate transactions;
    private final StorePolicy policy;
    private final Ids ids;

    public CatalogDraftServiceImpl(CatalogDraftMapper mapper,@Qualifier("productTx") TransactionTemplate transactions,
                                   StorePolicy policy,Ids ids) {
        this.mapper=mapper;this.transactions=transactions;this.policy=policy;this.ids=ids;
    }

    @Override
    public DraftCreated create(long actor,String key,String nonce,DraftInput in) {
        if(in.category()<=0 || (in.brand()!=null && in.brand()<=0)) throw Fault.bad("INVALID_INPUT");
        CatalogInput.validatePrices(in.saleCents(),in.listCents());
        var fields=new CatalogDraftMapper.Fields(in.category(),in.brand(),CatalogInput.text(in.name(),128,false),
            CatalogInput.text(in.summary(),255,true),CatalogInput.text(in.spec(),128,false),in.saleCents(),in.listCents());
        String payload=String.join("\u001f",Long.toString(fields.category()),fields.name(),fields.summary(),
            fields.spec(),Long.toString(fields.saleCents()),Long.toString(fields.listCents()));
        // Unbranded requests keep the same digest as commands stored by older versions.
        byte[] hash=Secrets.digest(fields.brand()==null?payload:payload+"\u001f"+fields.brand());
        long shop=policy.requiredShop();
        try {
            return Objects.requireNonNull(transactions.execute(status->{
                var existing=mapper.recorded(shop,actor,key);
                if(existing.isPresent()) return result(existing.get(),hash);
                var command=new CatalogDraftMapper.Command(shop,actor,key,Secrets.digest(nonce),hash,ids.next(),ids.next());
                try { if(mapper.claim(command)!=1) throw Fault.unavailable(); }
                catch(DuplicateKeyException ex) { throw new CommandAlreadyClaimed(ex); }
                if(mapper.insertProduct(command,fields)!=1) {
                    throw Fault.bad(fields.brand()==null?"INVALID_DRAFT_CATEGORY":"INVALID_DRAFT_CLASSIFICATION");
                }
                if(mapper.insertSku(command,fields)!=1) throw Fault.unavailable();
                return new DraftCreated(Long.toString(command.product()),Long.toString(command.sku()));
            }));
        } catch(CommandAlreadyClaimed ex) {
            // A concurrent claim can become visible only after this transaction rolls back.
            return mapper.recorded(shop,actor,key).map(r->result(r,hash))
                .orElseThrow(()->Fault.conflict("DRAFT_REQUEST_CONFLICT"));
        }
    }

    private static DraftCreated result(CatalogDraftMapper.Recorded recorded,byte[] hash) {
        if(!MessageDigest.isEqual(recorded.requestHash(),hash)) throw Fault.conflict("DRAFT_REQUEST_CONFLICT");
        return new DraftCreated(recorded.productId(),recorded.skuId());
    }

    private static final class CommandAlreadyClaimed extends RuntimeException {
        CommandAlreadyClaimed(DuplicateKeyException cause) { super(cause); }
    }
}
