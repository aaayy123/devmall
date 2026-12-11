CREATE TABLE IF NOT EXISTS order_after_sale (
    id BIGINT NOT NULL COMMENT '售后申请编号',
    order_id BIGINT NOT NULL COMMENT '订单编号',
    shop_id BIGINT NOT NULL COMMENT '订单所属店铺',
    user_id BIGINT NOT NULL COMMENT '发起申请的顾客',
    request_key BINARY(32) NOT NULL COMMENT '申请幂等键摘要',
    reason VARCHAR(16) NOT NULL CHECK (reason IN ('QUALITY','DELIVERY','OTHER')) COMMENT '售后问题类型',
    description VARCHAR(500) NOT NULL COMMENT '顾客的问题说明',
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED','WITHDRAWN')) COMMENT '审核状态',
    review_note VARCHAR(500) NULL COMMENT '提供给顾客的审核结果',
    active_order_id BIGINT GENERATED ALWAYS AS (CASE WHEN status IN ('PENDING','APPROVED') THEN order_id END) STORED,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '申请时间 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_after_sale_request (order_id,user_id,request_key),
    UNIQUE KEY uk_after_sale_active (active_order_id),
    KEY ix_after_sale_owner (order_id,user_id,id DESC),
    KEY ix_after_sale_queue (shop_id,status,id DESC),
    KEY ix_after_sale_recent (shop_id,id DESC),
    CHECK ((review_note IS NOT NULL) = (status IN ('APPROVED','REJECTED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='自营订单售后申请';

CREATE TABLE IF NOT EXISTS order_after_sale_event (
    case_id BIGINT NOT NULL COMMENT '售后申请编号',
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED','WITHDRAWN')) COMMENT '写入时的售后状态',
    actor_id BIGINT NOT NULL COMMENT '执行操作的认证主体',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间 UTC',
    PRIMARY KEY (case_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='售后状态审计';
