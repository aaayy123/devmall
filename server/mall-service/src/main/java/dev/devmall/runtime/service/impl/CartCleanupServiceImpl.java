package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.CartCleanupService;
import dev.devmall.runtime.service.CartService;
import dev.devmall.runtime.mapper.CartCleanupMapper;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class CartCleanupServiceImpl implements CartCleanupService {
    private static final Logger LOG=LoggerFactory.getLogger(CartCleanupServiceImpl.class);
    private final CartCleanupMapper cartCleanupMapper;
    private final CartService cart;

    public CartCleanupServiceImpl(CartCleanupMapper cartCleanupMapper, CartService cart){this.cartCleanupMapper=cartCleanupMapper;this.cart=cart;}

    @Override
    public void verify(long user,long sku,int quantity,long version){cart.verifyVersion(user,sku,quantity,version);}

    // Called inside the order transaction; it records work, without touching the cart domain.
    @Override
    public void enqueue(long order,long user,long sku,int quantity,long version){cartCleanupMapper.enqueue(order,user,sku,quantity,version);}

    @Override
    public void forOrder(long order,long user){
        try { drain(cartCleanupMapper.readyForOrder(order,user)); }
        catch (DataAccessException ignored) { LOG.warn("Cannot read cart cleanup tasks for order {}",order); }
    }

    @Scheduled(initialDelay=10000,fixedDelay=5000)
    void poll(){
        try { drain(cartCleanupMapper.readyForPoll()); }
        catch (DataAccessException ignored) { LOG.warn("Cart cleanup poll temporarily unavailable"); }
    }

    private void drain(List<CartCleanupMapper.Task> tasks){
        for (var task:tasks) {
            if(cartCleanupMapper.claim(task)!=1) continue;
            try {
                // The original cart version makes a retry safe after a crash before acknowledgement.
                cart.cleanAfterCheckout(task.user(),task.sku(),task.quantity(),task.version());
                cartCleanupMapper.complete(task);
            } catch (DataAccessException ignored) {
                LOG.warn("Cart cleanup will retry for order {}",task.order());
            }
        }
    }
}
