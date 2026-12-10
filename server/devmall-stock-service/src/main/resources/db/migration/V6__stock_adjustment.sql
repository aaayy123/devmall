CREATE TABLE IF NOT EXISTS stock_adjustment (
    id BIGINT NOT NULL COMMENT '盘点调整流水号',
    shop_id BIGINT NOT NULL COMMENT '调整时的自营店铺',
    product_id BIGINT NOT NULL COMMENT '调整时的商品归属',
    sku_id BIGINT NOT NULL COMMENT '调整规格',
    actor_id BIGINT NOT NULL COMMENT '认证操作者',
    request_key VARBINARY(80) NOT NULL COMMENT '幂等请求标识',
    nonce_hash BINARY(32) NOT NULL COMMENT '一次性请求标识摘要',
    quantity BIGINT NOT NULL CHECK (quantity BETWEEN -100000 AND 100000 AND quantity <> 0) COMMENT '可售差异',
    available_before BIGINT NOT NULL CHECK (available_before BETWEEN 0 AND 9000000000000000) COMMENT '调整前的可售量',
    reason VARCHAR(200) NOT NULL COMMENT '盘点原因',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '调整时间 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_adjustment_request (shop_id,actor_id,request_key),
    UNIQUE KEY uk_adjustment_nonce (shop_id,actor_id,nonce_hash),
    KEY ix_adjustment_history (shop_id,product_id,sku_id,id DESC),
    CHECK (available_before + quantity BETWEEN 0 AND 9000000000000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SKU 盘点调整流水';
