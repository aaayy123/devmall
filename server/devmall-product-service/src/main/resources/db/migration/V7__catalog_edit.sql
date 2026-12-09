CREATE TABLE IF NOT EXISTS catalog_edit (
    product_id BIGINT NOT NULL COMMENT '自营商品',
    product_version BIGINT NOT NULL COMMENT '保存后的商品版本',
    shop_id BIGINT NOT NULL COMMENT '编辑时的自营店铺',
    actor_id BIGINT NOT NULL COMMENT '认证操作者',
    metadata_changed TINYINT NOT NULL CHECK (metadata_changed IN (0,1)) COMMENT '基本信息是否变化',
    variants_changed INT NOT NULL CHECK (variants_changed BETWEEN 0 AND 30) COMMENT '本次变更规格数',
    old_price BIGINT NOT NULL COMMENT '变更前最低展示价（分）',
    new_price BIGINT NOT NULL COMMENT '变更后最低展示价（分）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '编辑时间 UTC',
    PRIMARY KEY (product_id,product_version),
    CHECK (metadata_changed=1 OR variants_changed>0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='运营商品编辑审计流水';
