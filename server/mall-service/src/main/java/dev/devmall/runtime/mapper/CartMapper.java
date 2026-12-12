package dev.devmall.runtime.mapper;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CartMapper {
    record Row(long sku, String product, String shop, int amount, String version, boolean checked) {}
    record SavedRow(long sku, long product, long shop, String name, String spec, int amount, long version) {}
    record MergeRecord(byte[] hash, String result) {}

    List<Row> lines(@Param("user") long user);
    List<Row> linesBySku(@Param("user") long user, @Param("skus") List<Long> skus, @Param("lock") boolean lock);
    Optional<byte[]> requestHash(@Param("user") long user, @Param("operation") String operation, @Param("key") byte[] key);
    void claimRequest(@Param("id") long id, @Param("user") long user, @Param("operation") String operation,
                      @Param("result") long result, @Param("key") byte[] key, @Param("body") byte[] body,
                      @Param("nonce") byte[] nonce);
    List<SavedRow> savedItems(@Param("user") long user, @Param("after") long after, @Param("limit") int limit);
    Optional<Row> lockCartItem(@Param("user") long user, @Param("sku") long sku);
    Optional<SavedRow> lockSavedItem(@Param("user") long user, @Param("sku") long sku);
    void saveRemainder(@Param("user") long user, @Param("item") SavedRow item);
    int consumeSaved(@Param("user") long user, @Param("sku") long sku, @Param("quantity") int quantity);
    int restoreQuantity(@Param("user") long user, @Param("sku") long sku, @Param("quantity") int quantity);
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
