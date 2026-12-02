-- Serializes reserve, commit and close for an order even before a SKU lock exists.
CREATE TABLE IF NOT EXISTS stock_order_guard (
    order_id BIGINT NOT NULL COMMENT '订单 ID',
    state TINYINT NOT NULL CHECK (state IN (0,1,2,3)) COMMENT '0 初始化 1 已预留 2 已扣减 3 已关闭',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '建立 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新 UTC',
    PRIMARY KEY (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单库存预留守卫';
