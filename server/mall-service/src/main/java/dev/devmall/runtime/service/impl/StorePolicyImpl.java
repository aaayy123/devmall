package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.mapper.ProductMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class StorePolicyImpl implements StorePolicy {
    private final ProductMapper productMapper;
    private final boolean legacy;

    public StorePolicyImpl(ProductMapper productMapper,
                       @Value("${DEVMALL_DB_MODE:prod}") String mode,
                       @Value("${DEVMALL_COMMERCE_MODE:single}") String commerceMode){
        this.productMapper=productMapper;
        this.legacy="dev".equals(mode) && "legacy".equals(commerceMode);
    }
    @Override
    public boolean legacy(){return legacy;}
    @Override
    public Long publicShop(){return legacy?null:requiredShop();}
    @Override
    public long requiredShop(){return productMapper.activeSelfShop().orElseThrow(Fault::unavailable);}
    @Override
    public void requirePublic(long shop){
        Long allowed=publicShop();
        if(allowed!=null && allowed!=shop) throw Fault.missing();
    }
}
