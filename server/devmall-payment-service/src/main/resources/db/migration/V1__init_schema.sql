-- DevMall / payment / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `payment` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    channel VARCHAR(24) NOT NULL COMMENT '渠道',
    provider_trade_no VARCHAR(128) NULL COMMENT '渠道交易号',
    amount BIGINT NOT NULL CHECK (amount BETWEEN 0 AND 9000000000000000) COMMENT '应付（分）',
    status TINYINT NOT NULL CHECK (status IN (10,20,30,40,50)) COMMENT '10 待支付 20 成功 30 已关闭 40 待核对 50 失败',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_provider_trade (channel,provider_trade_no),
    KEY ix_payment_owner (user_id,order_id,create_time DESC,id DESC),
    KEY ix_payment_recheck (status,update_time,id),
    CHECK (amount > 0 OR channel = 'INTERNAL')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='支付尝试，零元仅走内部结清';

CREATE TABLE IF NOT EXISTS `payment_log` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    payment_id BIGINT NOT NULL COMMENT '支付 ID',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    channel VARCHAR(24) NOT NULL COMMENT '渠道',
    provider_event_id VARCHAR(128) NOT NULL COMMENT '渠道事件号',
    payload_hash BINARY(32) NOT NULL COMMENT '回调体摘要',
    received_amount BIGINT NOT NULL CHECK (received_amount BETWEEN 0 AND 9000000000000000) COMMENT '实收（分）',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 待处理 1 已接受 2 核验失败',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_callback (channel,provider_event_id),
    KEY ix_payment_events (payment_id,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='支付回调通知，先验签后存摘要';

CREATE TABLE IF NOT EXISTS `payment_settlement` (
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    payment_id BIGINT NOT NULL COMMENT '唯一接受的支付 ID',
    captured_amount BIGINT NOT NULL CHECK (captured_amount BETWEEN 0 AND 9000000000000000) COMMENT '确认收款（分）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (order_id),
    UNIQUE KEY uk_settled_payment (payment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='同一订单只接受一次支付';

CREATE TABLE IF NOT EXISTS `refund` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    payment_id BIGINT NOT NULL COMMENT '归属支付',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    business_ref VARCHAR(80) NOT NULL COMMENT '业务幂等键',
    provider_refund_no VARCHAR(128) NULL COMMENT '渠道退款号',
    amount BIGINT NOT NULL CHECK (amount BETWEEN 0 AND 9000000000000000) COMMENT '退款额（分）',
    status TINYINT NOT NULL CHECK (status IN (10,20,30,40)) COMMENT '10 待退款 20 已退款 30 失败 40 核对',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_refund_business (payment_id,business_ref),
    KEY ix_refund_owner (user_id,order_id,create_time DESC,id),
    KEY ix_refund_recheck (status,update_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='退款单，累计退款在支付行锁下核对';

CREATE TABLE IF NOT EXISTS `local_message` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    event_key VARCHAR(96) NOT NULL COMMENT '全局事件唯一键',
    topic VARCHAR(96) NOT NULL COMMENT '消息主题',
    payload JSON NOT NULL COMMENT '事件负载，禁止明文个人信息',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 待发送 1 发送成功 2 死信',
    retry_count BIGINT NOT NULL CHECK (retry_count BETWEEN 0 AND 1000) COMMENT '重试次数',
    next_retry_time DATETIME(3) NOT NULL COMMENT '下次可重试（UTC）',
    lease_until DATETIME(3) NULL COMMENT '认领到期（UTC）',
    lease_owner VARCHAR(64) NULL COMMENT '认领节点',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_event (event_key),
    KEY ix_dispatch (status,next_retry_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='本地事件表：事务内记录，提交后发送';

CREATE TABLE IF NOT EXISTS `mq_consume_record` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    consumer_group VARCHAR(64) NOT NULL COMMENT '消费组',
    event_key VARCHAR(96) NOT NULL COMMENT '事件唯一键',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_group_event (consumer_group,event_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='消费组幂等记录';

CREATE TABLE IF NOT EXISTS `undo_log` (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '内部流水',
    branch_id BIGINT NOT NULL COMMENT '分支号',
    xid VARCHAR(128) NOT NULL COMMENT '全局事务 ID',
    context VARCHAR(128) NOT NULL COMMENT '序列化上下文',
    rollback_info LONGBLOB NOT NULL COMMENT '回滚数据',
    log_status INT NOT NULL COMMENT 'Seata 状态',
    log_created DATETIME(6) NOT NULL COMMENT 'Seata 创建时间',
    log_modified DATETIME(6) NOT NULL COMMENT 'Seata 修改时间',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_xid_branch (xid,branch_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Seata AT 预留；当前业务不启用 AT';

CREATE TABLE IF NOT EXISTS `request_idempotency` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    operation VARCHAR(48) NOT NULL COMMENT '业务操作',
    request_key BINARY(32) NOT NULL COMMENT '幂等键摘要',
    request_hash BINARY(32) NOT NULL COMMENT '规范化请求摘要',
    nonce_hash BINARY(32) NOT NULL COMMENT '一次性随机数摘要',
    expires_at DATETIME(3) NOT NULL COMMENT '记录过期（UTC）',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 处理中 1 已完成 2 失败',
    result_id BIGINT NULL COMMENT '业务结果 ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_request (user_id,operation,request_key),
    UNIQUE KEY uk_nonce (user_id,operation,nonce_hash),
    KEY ix_expiry (expires_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='关键写请求去重与同键参数冲突检测';
