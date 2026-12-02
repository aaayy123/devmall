-- Persist local coordinator progress without changing its public order status enum.
SET SESSION time_zone = '+00:00';
CREATE TABLE IF NOT EXISTS order_flow (
    order_id BIGINT NOT NULL COMMENT '雪花订单 ID',
    user_id BIGINT NOT NULL COMMENT '购买者主体',
    phase TINYINT NOT NULL CHECK (phase IN (0,1,2,3,4,5)) COMMENT '0 预留中 1 待支付 2 收款处理中 3 取消处理中 4 收款完成 5 已关闭',
    failure_code VARCHAR(32) DEFAULT NULL COMMENT '明确失败原因',
    due_at DATETIME(3) NOT NULL COMMENT '付款截止 UTC',
    retry_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最早重试 UTC',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '建立 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新 UTC',
    PRIMARY KEY (order_id),
    KEY ix_flow_resume (phase,retry_at,order_id),
    KEY ix_flow_due (phase,due_at,order_id),
    KEY ix_flow_owner (user_id,order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单跨库幂等工作流';
