CREATE TABLE IF NOT EXISTS order_review (
    id BIGINT NOT NULL COMMENT '评价编号',
    shop_id BIGINT NOT NULL COMMENT '购买店铺',
    user_id BIGINT NOT NULL COMMENT '订单顾客',
    order_id BIGINT NOT NULL COMMENT '已完成订单',
    order_item_id BIGINT NOT NULL COMMENT '实际购买的订单行',
    product_id BIGINT NOT NULL COMMENT '订单行商品',
    sku_id BIGINT NOT NULL COMMENT '订单行规格',
    product_name VARCHAR(128) NOT NULL COMMENT '购买时商品名称',
    sku_label VARCHAR(128) NOT NULL COMMENT '购买时规格',
    rating TINYINT NOT NULL CHECK (rating BETWEEN 1 AND 5) COMMENT '顾客评分',
    content VARCHAR(500) NOT NULL CHECK (CHAR_LENGTH(TRIM(content)) > 0) COMMENT '购买体验',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '提交时间 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_review_item (order_id,order_item_id),
    UNIQUE KEY uk_review_sku (order_id,sku_id),
    KEY ix_review_queue (shop_id,id DESC),
    KEY ix_review_product (shop_id,product_id,id DESC),
    KEY ix_review_variant (shop_id,product_id,sku_id,id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='已购订单行评价';

CREATE TABLE IF NOT EXISTS order_review_decision (
    review_id BIGINT NOT NULL COMMENT '已购评价编号',
    actor_id BIGINT NOT NULL COMMENT '认证审核人',
    verdict VARCHAR(8) NOT NULL CHECK (verdict IN ('APPROVED','REJECTED')) COMMENT '终审结果',
    note VARCHAR(200) NULL COMMENT '仅订单顾客和运营可见的审核说明',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '审核时间 UTC',
    PRIMARY KEY (review_id),
    CHECK (verdict <> 'REJECTED' OR (note IS NOT NULL AND CHAR_LENGTH(TRIM(note)) > 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='已购评价的唯一审核结果';
