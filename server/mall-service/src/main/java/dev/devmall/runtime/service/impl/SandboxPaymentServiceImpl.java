package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.SandboxPaymentService;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.PaymentMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SandboxPaymentServiceImpl implements SandboxPaymentService {
    private final PaymentMapper paymentMapper;
    private final TransactionTemplate transactions;
    private final Ids ids;
    private final boolean enabled;

    public SandboxPaymentServiceImpl(PaymentMapper paymentMapper, @Qualifier("paymentTx") TransactionTemplate transactions,Ids ids,
        @Value("${DEVMALL_DB_MODE:prod}") String mode,
        @Value("${DEVMALL_DEMO_PAYMENT:false}") String demoPayment){
        this.paymentMapper=paymentMapper;this.transactions=transactions;this.ids=ids;this.enabled="dev".equals(mode)&&"true".equals(demoPayment);
    }

    @Override
    public boolean enabled(){return enabled;}

    @Override
    public void settle(long order,long user,long amount){
        transactions.execute(status->{
            var channel=amount==0?"INTERNAL":"DEV_SANDBOX";
            var reference="sandbox-"+order;
            paymentMapper.upsertCapture(ids.next(),order,user,channel,reference,amount);
            long payment=paymentMapper.captureId(order,user,channel,reference,amount);
            paymentMapper.upsertSettlement(order,payment,amount);
            if(!paymentMapper.hasSettlement(order,payment,amount)) throw Fault.unavailable();
            return null;
        });
    }
}
