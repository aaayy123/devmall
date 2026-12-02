-- One active public store. Historical shop and order references are not rewritten.
CREATE TABLE IF NOT EXISTS storefront_config (
    slot TINYINT NOT NULL CHECK (slot=1) COMMENT '单例配置',
    shop_id BIGINT NOT NULL COMMENT '唯一自营店铺',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '建立 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新 UTC',
    PRIMARY KEY (slot)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='自营店配置';
