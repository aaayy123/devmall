package dev.devmall.runtime.service;

import java.util.List;

public interface CatalogTaxonomyService {
    int PAGE_SIZE = 30;
    int MAX_NAME = 80;
    long MAX_SORT = 9_000_000_000_000_000L;

    enum Kind { CATEGORY, BRAND }

    record Item(String id, String parentId, String name, long sortNo, boolean active, String version) {}
    record Page(List<Item> items, String next) {}
    record Options(List<CatalogService.Category> categories, List<CatalogService.Brand> brands) {}
    record Revision(String version, String name, long sortNo, boolean active, String actorId, long createdAt) {}
    record History(List<Revision> entries, String next) {}

    Page list(Kind kind, long after, String keyword);
    Options options();
    History history(Kind kind, long id, Long before);
    Item create(long actor, Kind kind, Long parent, String name, long sortNo);
    Item update(long actor, Kind kind, long id, long version, String name, long sortNo, boolean active);
}
