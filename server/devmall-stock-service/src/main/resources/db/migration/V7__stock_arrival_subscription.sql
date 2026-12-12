CREATE TABLE IF NOT EXISTS stock_arrival_subscription (
    id BIGINT NOT NULL COMMENT '本轮订阅编号，也是到货通知编号',
    shop_id BIGINT NOT NULL COMMENT '订阅时的自营店铺',
    product_id BIGINT NOT NULL COMMENT '商品编号',
    sku_id BIGINT NOT NULL COMMENT '缺货规格',
    user_id BIGINT NOT NULL COMMENT '订阅顾客',
    product_name VARCHAR(128) NOT NULL COMMENT '订阅时的商品名',
    spec_label VARCHAR(128) NOT NULL COMMENT '订阅时的规格展示',
    notified_at DATETIME(3) NULL COMMENT '首次恢复可售的时间 UTC',
    read_at DATETIME(3) NULL COMMENT '首次已读时间 UTC',
    pending TINYINT GENERATED ALWAYS AS (IF(notified_at IS NULL, 1, NULL)) STORED COMMENT '只约束等待中的订阅',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '订阅时间 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_arrival_waiter (sku_id,pending,shop_id,user_id),
    KEY ix_arrival_waiting (user_id,shop_id,pending,id DESC),
    KEY ix_arrival_notices (user_id,shop_id,notified_at DESC,id DESC),
    CHECK (read_at IS NULL OR notified_at IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='一次性到货订阅与站内通知';
