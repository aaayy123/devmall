-- DevMall / order / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `order_00` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    shop_id BIGINT NOT NULL COMMENT '店铺 ID',
    status TINYINT NOT NULL CHECK (status IN (10,20,30,40,50,60,70,80)) COMMENT '10 待付款 20 待发货 30 已发货 40 已送达 50 完成 60 关闭 70 待退款 80 已退款',
    goods_amount BIGINT NOT NULL CHECK (goods_amount BETWEEN 0 AND 9000000000000000) COMMENT '商品总额（分）',
    shipping_amount BIGINT NOT NULL CHECK (shipping_amount BETWEEN 0 AND 9000000000000000) COMMENT '运费（分）',
    discount_amount BIGINT NOT NULL CHECK (discount_amount BETWEEN 0 AND 9000000000000000) COMMENT '优惠（分）',
    payable_amount BIGINT NOT NULL CHECK (payable_amount BETWEEN 0 AND 9000000000000000) COMMENT '应付（分）',
    user_coupon_id BIGINT NULL COMMENT '用户券 ID',
    expires_at DATETIME(3) NOT NULL COMMENT '关单时间（UTC）',
    paid_at DATETIME(3) NULL COMMENT '实付时间（UTC）',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_order_owner (user_id,id),
    KEY ix_shard_shop (shop_id,create_time DESC,id DESC),
    CHECK (discount_amount <= goods_amount + shipping_amount AND payable_amount = goods_amount + shipping_amount - discount_amount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='每订单仅含同一店铺的商品';
CREATE TABLE IF NOT EXISTS `order_01` LIKE `order_00`;
CREATE TABLE IF NOT EXISTS `order_02` LIKE `order_00`;
CREATE TABLE IF NOT EXISTS `order_03` LIKE `order_00`;
CREATE TABLE IF NOT EXISTS `order_04` LIKE `order_00`;
CREATE TABLE IF NOT EXISTS `order_05` LIKE `order_00`;
CREATE TABLE IF NOT EXISTS `order_06` LIKE `order_00`;
CREATE TABLE IF NOT EXISTS `order_07` LIKE `order_00`;

CREATE TABLE IF NOT EXISTS `order_item_00` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    shop_id BIGINT NOT NULL COMMENT '店铺 ID',
    product_id BIGINT NOT NULL COMMENT '商品 ID',
    sku_id BIGINT NOT NULL COMMENT 'SKU ID',
    product_name VARCHAR(128) NOT NULL COMMENT '快照商品名',
    sku_label VARCHAR(128) NOT NULL COMMENT '快照规格',
    image_path VARCHAR(255) NULL COMMENT '快照图',
    sale_price BIGINT NOT NULL CHECK (sale_price BETWEEN 0 AND 9000000000000000) COMMENT '成交单价（分）',
    quantity BIGINT NOT NULL CHECK (quantity BETWEEN 1 AND 100000) COMMENT '数量',
    line_amount BIGINT NOT NULL CHECK (line_amount BETWEEN 0 AND 9000000000000000) COMMENT '行总额（分）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_item_owner (user_id,order_id,id),
    KEY ix_order_items (order_id,id),
    CHECK (CAST(sale_price AS DECIMAL(35,0)) * quantity = line_amount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='历史商品快照';
CREATE TABLE IF NOT EXISTS `order_item_01` LIKE `order_item_00`;
CREATE TABLE IF NOT EXISTS `order_item_02` LIKE `order_item_00`;
CREATE TABLE IF NOT EXISTS `order_item_03` LIKE `order_item_00`;
CREATE TABLE IF NOT EXISTS `order_item_04` LIKE `order_item_00`;
CREATE TABLE IF NOT EXISTS `order_item_05` LIKE `order_item_00`;
CREATE TABLE IF NOT EXISTS `order_item_06` LIKE `order_item_00`;
CREATE TABLE IF NOT EXISTS `order_item_07` LIKE `order_item_00`;

CREATE TABLE IF NOT EXISTS `order_status_log_00` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    event_key VARCHAR(96) NOT NULL COMMENT '幂等事件键',
    actor_user_id BIGINT NULL COMMENT '操作者，系统为空',
    from_status TINYINT NULL COMMENT '变更前状态',
    status TINYINT NOT NULL CHECK (status IN (10,20,30,40,50,60,70,80)) COMMENT '10 待付款 20 待发货 30 已发货 40 已送达 50 完成 60 关闭 70 待退款 80 已退款',
    reason_code VARCHAR(64) NOT NULL COMMENT '原因码',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_state_event (order_id,event_key),
    KEY ix_state_owner (user_id,order_id,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单状态变更日志';
CREATE TABLE IF NOT EXISTS `order_status_log_01` LIKE `order_status_log_00`;
CREATE TABLE IF NOT EXISTS `order_status_log_02` LIKE `order_status_log_00`;
CREATE TABLE IF NOT EXISTS `order_status_log_03` LIKE `order_status_log_00`;
CREATE TABLE IF NOT EXISTS `order_status_log_04` LIKE `order_status_log_00`;
CREATE TABLE IF NOT EXISTS `order_status_log_05` LIKE `order_status_log_00`;
CREATE TABLE IF NOT EXISTS `order_status_log_06` LIKE `order_status_log_00`;
CREATE TABLE IF NOT EXISTS `order_status_log_07` LIKE `order_status_log_00`;

CREATE TABLE IF NOT EXISTS `order_address_snapshot_00` (
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    receiver_cipher VARBINARY(2048) NOT NULL COMMENT '收件人的 AEAD 密文',
    phone_cipher VARBINARY(2048) NOT NULL COMMENT '手机号的 AEAD 密文',
    address_cipher VARBINARY(2048) NOT NULL COMMENT '详细地址的 AEAD 密文',
    key_version VARCHAR(32) NOT NULL COMMENT '密钥版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (order_id),
    KEY ix_address_owner (user_id,order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单加密收件资料快照';
CREATE TABLE IF NOT EXISTS `order_address_snapshot_01` LIKE `order_address_snapshot_00`;
CREATE TABLE IF NOT EXISTS `order_address_snapshot_02` LIKE `order_address_snapshot_00`;
CREATE TABLE IF NOT EXISTS `order_address_snapshot_03` LIKE `order_address_snapshot_00`;
CREATE TABLE IF NOT EXISTS `order_address_snapshot_04` LIKE `order_address_snapshot_00`;
CREATE TABLE IF NOT EXISTS `order_address_snapshot_05` LIKE `order_address_snapshot_00`;
CREATE TABLE IF NOT EXISTS `order_address_snapshot_06` LIKE `order_address_snapshot_00`;
CREATE TABLE IF NOT EXISTS `order_address_snapshot_07` LIKE `order_address_snapshot_00`;

CREATE TABLE IF NOT EXISTS `order_locator` (
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    shop_id BIGINT NOT NULL COMMENT '店铺 ID',
    shard_no TINYINT NOT NULL CHECK (shard_no BETWEEN 0 AND 7) COMMENT '订单桶',
    status TINYINT NOT NULL CHECK (status IN (10,20,30,40,50,60,70,80)) COMMENT '10 待付款 20 待发货 30 已发货 40 已送达 50 完成 60 关闭 70 待退款 80 已退款',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (order_id),
    KEY ix_user_orders (user_id,create_time DESC,order_id DESC),
    KEY ix_user_state (user_id,status,create_time DESC,order_id DESC),
    KEY ix_shop_orders (shop_id,create_time DESC,order_id DESC),
    KEY ix_admin_state (status,create_time DESC,order_id DESC),
    KEY ix_admin_recent (create_time DESC,order_id DESC),
    CHECK (MOD(order_id,8) = shard_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户及后台订单定位，同订单事务写入';

CREATE TABLE IF NOT EXISTS `order_close_task` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    order_id BIGINT NOT NULL COMMENT '雪花订单号',
    due_at DATETIME(3) NOT NULL COMMENT '可关单时间（UTC）',
    status TINYINT NOT NULL CHECK (status IN (0,1,2,3)) COMMENT '0 待认领 1 已认领 2 成功 3 死信',
    lease_token VARCHAR(64) NULL COMMENT '租约栅栏',
    lease_until DATETIME(3) NULL COMMENT '租约到期（UTC）',
    attempts BIGINT NOT NULL CHECK (attempts BETWEEN 0 AND 1000) COMMENT '重试次数',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_task (order_id),
    KEY ix_close_due (status,due_at,id),
    KEY ix_lease_recover (status,lease_until,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='关单租约任务，与订单同事务创建';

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
