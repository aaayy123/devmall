CREATE TABLE IF NOT EXISTS catalog_publication (
    product_id BIGINT NOT NULL COMMENT '每个草稿只执行一次首次发布',
    shop_id BIGINT NOT NULL COMMENT '当前自营店铺',
    actor_id BIGINT NOT NULL COMMENT '认证操作者',
    request_key VARBINARY(80) NOT NULL COMMENT '幂等请求标识',
    nonce_hash BINARY(32) NOT NULL COMMENT '一次性请求标识摘要',
    sku_count INT NOT NULL CHECK (sku_count BETWEEN 1 AND 30) COMMENT '已启用规格数量',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间 UTC',
    PRIMARY KEY (product_id),
    UNIQUE KEY uk_publication_request (shop_id,actor_id,request_key),
    UNIQUE KEY uk_publication_nonce (shop_id,actor_id,nonce_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='草稿首次发布审计与命令回执';
