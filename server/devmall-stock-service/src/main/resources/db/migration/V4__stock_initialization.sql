CREATE TABLE IF NOT EXISTS stock_initialization (
    sku_id BIGINT NOT NULL COMMENT '每个 SKU 只能初始化一次',
    product_id BIGINT NOT NULL COMMENT '商品归属快照',
    shop_id BIGINT NOT NULL COMMENT '服务端解析的自营店铺',
    actor_id BIGINT NOT NULL COMMENT '认证操作者',
    request_key VARBINARY(80) NOT NULL COMMENT '请求命令标识',
    nonce_hash BINARY(32) NOT NULL COMMENT '一次性请求标识摘要',
    initial_qty BIGINT NOT NULL CHECK (initial_qty BETWEEN 1 AND 100000) COMMENT '首次入库数量',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间 UTC',
    PRIMARY KEY (sku_id),
    UNIQUE KEY uk_initial_request (shop_id,actor_id,request_key),
    UNIQUE KEY uk_initial_nonce (shop_id,actor_id,nonce_hash),
    KEY ix_initial_product (shop_id,product_id,sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='首次入库审计，只允许插入和读取';
