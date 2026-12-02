CREATE TABLE IF NOT EXISTS catalog_draft_command (
    shop_id BIGINT NOT NULL COMMENT '自营店铺',
    actor_id BIGINT NOT NULL COMMENT '操作者，取自已验证会话',
    request_key VARBINARY(80) NOT NULL COMMENT '幂等键，大小写敏感',
    nonce_hash BINARY(32) NOT NULL COMMENT '一次性请求标识摘要',
    request_hash BINARY(32) NOT NULL COMMENT '规范化参数摘要',
    product_id BIGINT NOT NULL COMMENT '新建草稿的商品 ID',
    sku_id BIGINT NOT NULL COMMENT '首个规格 ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (shop_id,actor_id,request_key),
    UNIQUE KEY uk_catalog_draft_nonce (shop_id,actor_id,nonce_hash),
    UNIQUE KEY uk_catalog_draft_product (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='新建草稿审计及成功命令重放';
