package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.StockInitializationMapper;
import dev.devmall.runtime.service.StockInitializationService;
import dev.devmall.runtime.service.StorePolicy;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StockInitializationServiceImpl implements StockInitializationService {
    private final StorePolicy policy;
    private final ProductMapper products;
    private final StockInitializationMapper stock;
    private final TransactionTemplate tx;

    public StockInitializationServiceImpl(StorePolicy policy,ProductMapper products,StockInitializationMapper stock,
                                           @Qualifier("stockTx") TransactionTemplate tx) {
        this.policy=policy;this.products=products;this.stock=stock;this.tx=tx;
    }

    @Override
    public List<DraftInventory> draftInventory(long product) {
        long shop=policy.requiredShop();
        var skus=products.draftSkus(shop,product);
        if(skus.isEmpty()) throw Fault.missing();
        var counts=stock.rows(shop,product).stream().collect(Collectors.toMap(
            StockInitializationMapper.Initialized::sku,StockInitializationMapper.Initialized::quantity));
        return skus.stream().map(sku->new DraftInventory(Long.toString(sku.sku()),sku.label(),counts.get(sku.sku()))).toList();
    }

    @Override
    public Receipt initialize(long actor,long product,long sku,String key,String nonce,long quantity) {
        if(quantity<1 || quantity>MAX_INITIAL_QUANTITY) throw Fault.bad("INVALID_INPUT");
        long shop=policy.requiredShop();
        // Only draft SKU membership is read from catalog; all writes are a short local stock transaction.
        if(!products.ownsDraftSku(shop,product,sku)) throw Fault.missing();
        var command=new StockInitializationMapper.Command(shop,product,sku,actor,key,Secrets.digest(nonce),quantity);
        try {
            return Objects.requireNonNull(tx.execute(status->{
                var recorded=stock.find(shop,product,sku);
                if(recorded.isPresent()) return replay(command,recorded.get());
                if(stock.record(command)!=1 || stock.initialize(command)!=1) throw Fault.unavailable();
                return receipt(command);
            }));
        } catch(DuplicateKeyException raceOrReplay) {
            // Query after rollback so a committed winner is visible; never adjust the existing balance here.
            return stock.find(shop,product,sku).map(row->replay(command,row)).orElseThrow(StockInitializationServiceImpl::conflict);
        }
    }

    private static Receipt replay(StockInitializationMapper.Command command,StockInitializationMapper.Initialized row) {
        if(row.actor()!=command.actor() || row.quantity()!=command.quantity() || !row.requestKey().equals(command.key()))
            throw conflict();
        return receipt(command);
    }

    private static Receipt receipt(StockInitializationMapper.Command command) {
        return new Receipt(Long.toString(command.product()),Long.toString(command.sku()),command.quantity());
    }

    private static Fault conflict() { return Fault.conflict("INITIAL_STOCK_CONFLICT"); }
}
