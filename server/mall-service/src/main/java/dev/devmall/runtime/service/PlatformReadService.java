package dev.devmall.runtime.service;

import java.util.List;
import java.util.Map;

public interface PlatformReadService {
    record Overview(long userCount,long shopCount,long productCount,long orderCount) {}
    record ShopView(String id,String name,String ownerId,int status,long productCount,long orderCount) {}

    Map<String,String> health();
    Overview overview();
    List<ShopView> shops();
}
