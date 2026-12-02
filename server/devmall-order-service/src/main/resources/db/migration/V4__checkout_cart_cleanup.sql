-- Durable handoff. The cart database updates only the version captured at checkout.
CREATE TABLE IF NOT EXISTS order_cart_cleanup (
    order_id BIGINT NOT NULL COMMENT '订单 ID',
    user_id BIGINT NOT NULL COMMENT '仅该用户的购物车',
    sku_id BIGINT NOT NULL COMMENT 'SKU ID',
    cart_version BIGINT NOT NULL CHECK (cart_version >= 0) COMMENT '下单时购物车版本',
    quantity INT NOT NULL CHECK (quantity BETWEEN 1 AND 99) COMMENT '下单时数量',
    completed TINYINT NOT NULL DEFAULT 0 CHECK (completed IN (0,1)) COMMENT '是否已清理或原行已变更',
    retry_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下次可处理 UTC',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '建立 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新 UTC',
    PRIMARY KEY (order_id,sku_id),
    KEY ix_cart_cleanup_retry (completed,retry_at,order_id,sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='购物车版本化清理任务';
