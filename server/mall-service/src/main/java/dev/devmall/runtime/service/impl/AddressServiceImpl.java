package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.AddressService;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.AccountInput;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.AddressMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.support.TransactionTemplate;
import dev.devmall.runtime.dto.AddressSnapshot;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AddressServiceImpl implements AddressService {

    private final AddressMapper addressMapper;
    private final TransactionTemplate transactions;
    private final Ids ids;
    private final Secrets secrets;

    public AddressServiceImpl(AddressMapper addressMapper, @Qualifier("userTx") TransactionTemplate transactions, Ids ids, Secrets secrets) {
        this.addressMapper=addressMapper;this.transactions=transactions; this.ids=ids; this.secrets=secrets;
    }

    @Override
    public List<View> list(long user) {
        var selected=addressMapper.defaultId(user).orElse(null);
        return addressMapper.list(user).stream().map(row -> mask(user,row,selected))
            .sorted(Comparator.comparing(View::isDefault).reversed()).toList();
    }

    @Override
    public AddressSnapshot one(long user,long id) { return addressMapper.find(user,id).orElseThrow(Fault::missing); }

    private View mask(long user,AddressSnapshot row,Long defaultId) {
        var name=secrets.decrypt(user,"recipient",row.recipient());
        var phone=secrets.decrypt(user,"phone",row.phone());
        var address=secrets.decrypt(user,"address",row.address());
        int end=name.offsetByCodePoints(0,1);
        int head=address.offsetByCodePoints(0,Math.min(6,address.codePointCount(0,address.length())));
        return new View(Long.toString(row.id()),name.substring(0,end)+"**",phone.substring(0,3)+"****"+phone.substring(phone.length()-3),
            address.substring(0,head)+"***",defaultId!=null && defaultId==row.id());
    }

    @Override
    public View maskSnapshot(long user,AddressSnapshot snapshot) { return mask(user,snapshot,null); }

    private AddressSnapshot protectedInput(long user,long id,Input in) {
        var address=in.address().strip();
        if(address.length()<4 || address.codePoints().anyMatch(Character::isISOControl)) throw Fault.bad("INVALID_ADDRESS");
        return new AddressSnapshot(id,secrets.encrypt(user,"recipient",AccountInput.nickname(in.recipient())),
            secrets.encrypt(user,"phone",in.phone()),secrets.encrypt(user,"address",address),"v1");
    }

    @Override
    public View add(long user,Input in) {
        var row=protectedInput(user,ids.next(),in);
        transactions.execute(status->{
            addressMapper.lockOwner(user);
            if(addressMapper.count(user)>=30) throw Fault.conflict("ADDRESS_LIMIT");
            addressMapper.insert(user,row);
            if(addressMapper.defaultId(user).isEmpty()) addressMapper.storeDefault(user,row.id());
            return null;
        });
        return mask(user,row,addressMapper.defaultId(user).orElse(null));
    }

    @Override
    public void delete(long user,long id) {
        transactions.execute(status->{
            addressMapper.lockOwner(user);
            if(addressMapper.delete(user,id)!=1) throw Fault.missing();
            if(addressMapper.removeDefault(user,id)==1) addressMapper.latestId(user).ifPresent(next -> addressMapper.storeDefault(user,next));
            return null;
        });
    }

    @Override
    public View update(long user,long id,Input in) {
        var row=protectedInput(user,id,in);
        if(addressMapper.update(user,row)!=1) throw Fault.missing();
        return mask(user,row,addressMapper.defaultId(user).orElse(null));
    }

    @Override
    public void makeDefault(long user,long id) {
        transactions.execute(status->{
            addressMapper.lockOwner(user);
            one(user,id);
            addressMapper.storeDefault(user,id);
            return null;
        });
    }
}
