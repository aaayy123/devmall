package dev.devmall.runtime.service;

import java.sql.Timestamp;
import java.util.List;

public interface StockService {
    record Item(long sku,int quantity) {}

    void reserve(long order,Timestamp deadline,List<Item> items);
    void finish(long order,List<Item> items,boolean paid);
}
