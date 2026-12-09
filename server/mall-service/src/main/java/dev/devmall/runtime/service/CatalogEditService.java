package dev.devmall.runtime.service;

import java.util.List;

public interface CatalogEditService {
    int PAGE_SIZE = 30;

    record Variant(String id, String spec, long saleCents, long listCents, boolean enabled) {}
    record Editor(String id, String version, int status, String categoryId, String brandId, String name,
                  String summary, List<Variant> variants, String nextSku) {}
    record VariantEdit(Long id, String spec, long saleCents, long listCents) {}
    record Edit(long version, long category, Long brand, String name, String summary, List<VariantEdit> variants) {}
    record Saved(String productId, String version) {}

    Editor read(long product, long afterSku);

    Saved save(long actor, long product, Edit input);
}
