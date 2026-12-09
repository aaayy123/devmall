package dev.devmall.runtime.mapper;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CatalogEditMapper {
    record Product(long id, long version, int status, long category, Long brand, String name, String summary,
                   long displayPrice) {}
    record Variant(long id, String spec, long saleCents, long listCents, boolean enabled) {}
    record Fields(long category, Long brand, String name, String summary) {}
    record Audit(long actor, long version, boolean metadataChanged, int variantsChanged, long oldPrice, long newPrice) {}

    Optional<Product> read(@Param("shop") long shop, @Param("product") long product);
    Optional<Product> lockProduct(@Param("shop") long shop, @Param("product") long product);
    List<Variant> page(@Param("shop") long shop, @Param("product") long product, @Param("after") long after,
                       @Param("limit") int limit);
    Optional<Variant> variant(@Param("shop") long shop, @Param("product") long product, @Param("sku") long sku);
    Optional<Long> activeCategory(@Param("category") long category);
    Optional<Long> activeBrand(@Param("brand") long brand);
    long countVariants(@Param("shop") long shop, @Param("product") long product);
    long countSpec(@Param("shop") long shop, @Param("product") long product, @Param("spec") String spec);
    int insertDraftVariant(@Param("shop") long shop, @Param("product") long product, @Param("v") Variant variant);
    int updateVariant(@Param("shop") long shop, @Param("product") long product, @Param("v") Variant variant);
    Optional<Long> minimumPrice(@Param("shop") long shop, @Param("product") long product, @Param("enabled") boolean enabled);
    int updateProduct(@Param("shop") long shop, @Param("product") long product, @Param("version") long version,
                      @Param("fields") Fields fields, @Param("price") long price);
    int record(@Param("shop") long shop, @Param("product") long product, @Param("audit") Audit audit);
}
