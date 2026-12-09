CREATE TABLE IF NOT EXISTS order_shipment (
    order_id BIGINT NOT NULL COMMENT '订单号，每个订单记录一次发货',
    user_id BIGINT NOT NULL COMMENT '订单所属顾客',
    shop_id BIGINT NOT NULL COMMENT '订单所属店铺',
    actor_id BIGINT NOT NULL COMMENT '录入物流的操作人',
    carrier VARCHAR(64) NOT NULL COMMENT '物流公司',
    tracking_number VARCHAR(80) NOT NULL COMMENT '运单号，保留前导零',
    shipped_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发货时间 UTC',
    PRIMARY KEY (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单物流录入记录';
