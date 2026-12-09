CREATE TABLE IF NOT EXISTS stock_restock (
    id BIGINT NOT NULL COMMENT '补货流水号',
    shop_id BIGINT NOT NULL COMMENT '补货时的自营店铺',
    product_id BIGINT NOT NULL COMMENT '补货时的商品归属',
    sku_id BIGINT NOT NULL COMMENT '补货规格',
    actor_id BIGINT NOT NULL COMMENT '认证操作者',
    request_key VARBINARY(80) NOT NULL COMMENT '幂等请求标识',
    nonce_hash BINARY(32) NOT NULL COMMENT '一次性请求标识摘要',
    quantity BIGINT NOT NULL CHECK (quantity BETWEEN 1 AND 100000) COMMENT '补货数量',
    reason VARCHAR(200) NOT NULL COMMENT '补货原因',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '补货时间 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_restock_request (shop_id,actor_id,request_key),
    UNIQUE KEY uk_restock_nonce (shop_id,actor_id,nonce_hash),
    KEY ix_restock_history (shop_id,product_id,sku_id,id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='运营补货流水，仅插入和读取';
