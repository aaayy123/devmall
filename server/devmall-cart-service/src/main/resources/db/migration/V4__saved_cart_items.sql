-- Keep zero-quantity rows so a later save never revives an old preview version.
CREATE TABLE IF NOT EXISTS cart_saved_item (
    user_id BIGINT NOT NULL COMMENT '登录顾客 ID',
    sku_id BIGINT NOT NULL COMMENT '保留购买意向的规格 ID',
    product_id BIGINT NOT NULL COMMENT '原商品 ID',
    shop_id BIGINT NOT NULL COMMENT '原店铺 ID',
    product_name VARCHAR(128) NOT NULL COMMENT '下架时显示的商品名称快照',
    spec_name VARCHAR(64) NOT NULL COMMENT '下架时显示的规格快照',
    quantity INT NOT NULL CHECK (quantity >= 0) COMMENT '未恢复件数，零表示已清空',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '每次拆分、恢复或移除均递增',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (user_id,sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='购物车缺货余量，仅保留意向，不占库存';
