-- A merge key and all accepted SKU updates commit in the same cart transaction.
CREATE TABLE IF NOT EXISTS guest_cart_merge (
    user_id BIGINT NOT NULL COMMENT '登录主体',
    merge_key BINARY(32) NOT NULL COMMENT '请求键摘要',
    request_hash BINARY(32) NOT NULL COMMENT '规范化输入摘要',
    result_json JSON NOT NULL COMMENT '未合并 SKU（不含 PII）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '建立 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新 UTC',
    PRIMARY KEY (user_id,merge_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='游客车幂等合并';
