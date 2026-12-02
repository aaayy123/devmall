-- DevMall / stock / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `stock` (
    sku_id BIGINT NOT NULL COMMENT 'SKU ID',
    capacity_qty BIGINT NOT NULL CHECK (capacity_qty BETWEEN 0 AND 9000000000000000) COMMENT '库存总量',
    available_qty BIGINT NOT NULL CHECK (available_qty BETWEEN 0 AND 9000000000000000) COMMENT '可售',
    reserved_qty BIGINT NOT NULL CHECK (reserved_qty BETWEEN 0 AND 9000000000000000) COMMENT '锁定',
    sold_qty BIGINT NOT NULL CHECK (sold_qty BETWEEN 0 AND 9000000000000000) COMMENT '已销售',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (sku_id),
    CHECK (available_qty + reserved_qty + sold_qty = capacity_qty)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SKU 权威库存；可售+锁定+售出等于总量';

CREATE TABLE IF NOT EXISTS `stock_log` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    sku_id BIGINT NOT NULL COMMENT 'SKU ID',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    event_key VARCHAR(96) NOT NULL COMMENT '事件键',
    delta_qty BIGINT NOT NULL COMMENT '数量变化',
    status TINYINT NOT NULL CHECK (status IN (1,2,3,4)) COMMENT '1 锁定 2 扣减 3 回补 4 入库',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_event (event_key,sku_id,status),
    KEY ix_sku_history (sku_id,create_time,id),
    KEY ix_stock_order (order_id,sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='库存动作幂等日志';

CREATE TABLE IF NOT EXISTS `stock_lock_record` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    sku_id BIGINT NOT NULL COMMENT 'SKU ID',
    quantity BIGINT NOT NULL CHECK (quantity BETWEEN 1 AND 100000) COMMENT '锁定量',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 锁定 1 已扣减 2 已释放',
    expires_at DATETIME(3) NOT NULL COMMENT '预留到期（UTC）',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_lock (order_id,sku_id),
    KEY ix_lock_due (status,expires_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='每单每 SKU 唯一预留';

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
