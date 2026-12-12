package dev.devmall.runtime.mapper;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CartMapper {
    record Row(long sku, String product, String shop, int amount, String version, boolean checked) {}
    record MergeRecord(byte[] hash, String result) {}

    List<Row> lines(@Param("user") long user);
    List<Row> reorderLines(@Param("user") long user, @Param("skus") List<Long> skus, @Param("lock") boolean lock);
    Optional<byte[]> reorderHash(@Param("user") long user, @Param("key") byte[] key);
    void claimReorder(@Param("id") long id, @Param("user") long user, @Param("order") long order,
                      @Param("key") byte[] key, @Param("body") byte[] body, @Param("nonce") byte[] nonce);
    int select(@Param("user") long user, @Param("sku") long sku, @Param("checked") boolean checked);
    Optional<MergeRecord> findMerge(@Param("user") long user, @Param("key") byte[] key);
    void insertMerge(@Param("user") long user, @Param("key") byte[] key, @Param("body") byte[] body, @Param("json") String json);
    void mergeLine(@Param("id") long id, @Param("user") long user, @Param("sku") long sku, @Param("product") long product, @Param("shop") long shop, @Param("qty") int qty);
    int increment(@Param("user") long user, @Param("sku") long sku);
    void insertOne(@Param("id") long id, @Param("user") long user, @Param("sku") long sku, @Param("product") long product, @Param("shop") long shop);
    int setQuantity(@Param("user") long user, @Param("sku") long sku, @Param("quantity") int quantity);
    int delete(@Param("user") long user, @Param("sku") long sku);
    boolean matchesCheckout(@Param("user") long user, @Param("sku") long sku, @Param("quantity") int quantity, @Param("version") long version);
    void cleanVersion(@Param("user") long user, @Param("sku") long sku, @Param("quantity") int quantity, @Param("version") long version);

}
