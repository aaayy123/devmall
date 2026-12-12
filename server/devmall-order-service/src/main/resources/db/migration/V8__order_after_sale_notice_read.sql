CREATE TABLE IF NOT EXISTS order_after_sale_notice_read (
    case_id BIGINT NOT NULL COMMENT '售后申请编号',
    status VARCHAR(16) NOT NULL CHECK (status IN ('APPROVED','REJECTED','COMPLETED')) COMMENT '已读的售后进度',
    user_id BIGINT NOT NULL COMMENT '申请所属顾客',
    read_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次阅读时间 UTC',
    PRIMARY KEY (case_id,status,user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='顾客售后进度通知已读回执';

CREATE INDEX ix_after_sale_inbox ON order_after_sale (user_id,shop_id);
