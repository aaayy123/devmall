-- DevMall / promotion / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `coupon_template` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    shop_id BIGINT NULL COMMENT '店铺券，空为平台券',
    title VARCHAR(96) NOT NULL COMMENT '标题',
    threshold_amount BIGINT NOT NULL CHECK (threshold_amount BETWEEN 0 AND 9000000000000000) COMMENT '最低消费（分）',
    discount_amount BIGINT NOT NULL CHECK (discount_amount BETWEEN 0 AND 9000000000000000) COMMENT '减免额（分）',
    total_qty BIGINT NOT NULL CHECK (total_qty BETWEEN 0 AND 9000000000000000) COMMENT '发布总额',
    claimed_qty BIGINT NOT NULL CHECK (claimed_qty BETWEEN 0 AND 9000000000000000) COMMENT '已领取',
    starts_at DATETIME(3) NOT NULL COMMENT '生效（UTC）',
    ends_at DATETIME(3) NOT NULL COMMENT '失效（UTC）',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 草稿 1 发布 2 停用',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_coupon_active (status,ends_at,id),
    CHECK (claimed_qty <= total_qty AND ends_at > starts_at),
    CHECK (discount_amount > 0 AND discount_amount <= threshold_amount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='券模板与领取上限';

CREATE TABLE IF NOT EXISTS `user_coupon` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    template_id BIGINT NOT NULL COMMENT '模板 ID',
    order_id BIGINT NULL COMMENT '关联交易',
    status TINYINT NOT NULL CHECK (status IN (0,1,2,3)) COMMENT '0 可用 1 锁定 2 已用 3 已过期',
    expires_at DATETIME(3) NOT NULL COMMENT '到期（UTC）',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_claim_once (user_id,template_id),
    KEY ix_coupon_owner (user_id,status,expires_at,id),
    KEY ix_coupon_order (order_id,id),
    CHECK ((status IN (1,2) AND order_id IS NOT NULL) OR (status IN (0,3) AND order_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='默认每个用户每模板最多一张券';

CREATE TABLE IF NOT EXISTS `coupon_operation_log` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    coupon_id BIGINT NOT NULL COMMENT '用户券 ID',
    status TINYINT NOT NULL CHECK (status IN (1,2,3)) COMMENT '1 锁定 2 使用 3 回补',
    event_key VARCHAR(96) NOT NULL COMMENT '事件键',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_coupon_transition (coupon_id,order_id,status),
    UNIQUE KEY uk_coupon_event (event_key,coupon_id,status),
    KEY ix_coupon_action_user (user_id,order_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='锁定、使用、回补分别幂等';

CREATE TABLE IF NOT EXISTS `flash_sale_session` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    title VARCHAR(96) NOT NULL COMMENT '名称',
    starts_at DATETIME(3) NOT NULL COMMENT '开始（UTC）',
    ends_at DATETIME(3) NOT NULL COMMENT '结束（UTC）',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 草稿 1 已发布 2 停用',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_schedule (status,starts_at,ends_at,id),
    CHECK (ends_at > starts_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='活动时间为 [开始,结束)';

CREATE TABLE IF NOT EXISTS `flash_sale_product` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    session_id BIGINT NOT NULL COMMENT '场次 ID',
    sku_id BIGINT NOT NULL COMMENT 'SKU ID',
    product_id BIGINT NOT NULL COMMENT '商品 ID',
    shop_id BIGINT NOT NULL COMMENT '店铺 ID',
    sale_price BIGINT NOT NULL CHECK (sale_price BETWEEN 0 AND 9000000000000000) COMMENT '活动价（分）',
    total_qty BIGINT NOT NULL CHECK (total_qty BETWEEN 0 AND 9000000000000000) COMMENT '活动库存',
    used_qty BIGINT NOT NULL CHECK (used_qty BETWEEN 0 AND 9000000000000000) COMMENT '已占用',
    per_user_limit BIGINT NOT NULL CHECK (per_user_limit BETWEEN 1 AND 99) COMMENT '单用户限量',
    warmup_state TINYINT NOT NULL CHECK (warmup_state IN (0,1,2)) COMMENT '0 未就绪 1 已预热 2 需重建',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_session_sku (session_id,sku_id),
    KEY ix_sale_shop (shop_id,session_id,id),
    CHECK (used_qty <= total_qty)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='秒杀配置与权威配额';

CREATE TABLE IF NOT EXISTS `flash_sale_order` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    flash_product_id BIGINT NOT NULL COMMENT '秒杀商品 ID',
    order_id BIGINT NULL COMMENT '最终订单号',
    quantity BIGINT NOT NULL CHECK (quantity BETWEEN 1 AND 99) COMMENT '购买量',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 待建单 1 成功 2 失败',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_participation (user_id,flash_product_id),
    UNIQUE KEY uk_flash_order (order_id),
    KEY ix_flash_pending (status,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='同场次商品用户只参与一次';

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
