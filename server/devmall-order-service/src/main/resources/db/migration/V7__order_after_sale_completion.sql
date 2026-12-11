CREATE TABLE IF NOT EXISTS order_after_sale_completion (
    case_id BIGINT NOT NULL COMMENT '已审核通过的售后申请',
    actor_id BIGINT NOT NULL COMMENT '登记完成的运营人员',
    note VARCHAR(500) NOT NULL COMMENT '提供给顾客的处理结果',
    completed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '登记完成时间 UTC',
    PRIMARY KEY (case_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='售后处理结果';
