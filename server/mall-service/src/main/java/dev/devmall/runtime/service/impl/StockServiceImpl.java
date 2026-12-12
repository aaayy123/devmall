package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.StockService;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.StockArrivalMapper;
import dev.devmall.runtime.mapper.StockMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class StockServiceImpl implements StockService {
    private static final int NEW=0, RESERVED=1, SOLD=2, CLOSED=3;
    private final StockMapper stockMapper;
    private final TransactionTemplate transactions;
    private final Ids ids;
    private final StockArrivalMapper arrivals;

    public StockServiceImpl(StockMapper stockMapper, @Qualifier("stockTx") TransactionTemplate transactions,
            Ids ids, StockArrivalMapper arrivals) {
        this.stockMapper = stockMapper;
        this.transactions = transactions;
        this.ids = ids;
        this.arrivals = arrivals;
    }

    private void requireLive(Timestamp deadline){
        if(!stockMapper.before(deadline)) throw Fault.conflict("ORDER_EXPIRED");
    }

    @Override
    public void reserve(long order,Timestamp deadline,List<Item> items){
        transactions.execute(status->{
            stockMapper.ensureOrderGuard(order);
            int phase=stockMapper.lockOrder(order);
            if(phase==CLOSED) throw Fault.conflict("ORDER_EXPIRED");
            if(phase!=NEW) return null;
            requireLive(deadline);
            for(var item:items){
                // Order guard first, followed by all SKU rows in SKU order.
                if(stockMapper.lockSku(item.sku())==null) throw Fault.conflict("INSUFFICIENT_STOCK");
                var reservation=stockMapper.lockReservation(order,item.sku());
                if(reservation.isPresent()){
                    if(reservation.get().quantity()!=item.quantity()) throw Fault.unavailable();
                    continue;
                }
                if(stockMapper.moveToReserved(item.sku(),item.quantity())!=1) throw Fault.conflict("INSUFFICIENT_STOCK");
                stockMapper.insertReservation(ids.next(),order,item.sku(),item.quantity(),deadline);
                log(order,item.sku(),1,-item.quantity());
            }
            requireLive(deadline);
            stockMapper.orderState(order,RESERVED);
            return null;
        });
    }

    private void log(long order,long sku,int step,long delta){
        stockMapper.log(ids.next(),order,sku,step,delta,"order:"+order+":"+step);
    }

    @Override
    public void finish(long order,List<Item> items,boolean paid){
        transactions.execute(status->{
            stockMapper.ensureOrderGuard(order);
            int phase=stockMapper.lockOrder(order), terminal=paid?SOLD:CLOSED;
            if(phase==terminal) return null;
            if(phase>=SOLD) throw Fault.unavailable();
            for(var item:items){
                stockMapper.lockSku(item.sku());
                int expected=paid?1:2;
                var reservation=stockMapper.lockReservation(order,item.sku());
                if(reservation.isEmpty()){
                    if(!paid && phase==NEW) continue;
                    throw Fault.unavailable();
                }
                var current=reservation.get();
                if(current.quantity()!=item.quantity()) throw Fault.unavailable();
                if(current.status()==expected) continue;
                if(current.status()!=0 || stockMapper.moveFromReserved(item.sku(),item.quantity(),paid)!=1)
                    throw Fault.unavailable();
                if (!paid) arrivals.notifyAvailable(item.sku());
                stockMapper.reservationState(order,item.sku(),expected);
                log(order,item.sku(),paid?2:3,paid?0:item.quantity());
            }
            stockMapper.orderState(order,terminal);
            return null;
        });
    }
}
