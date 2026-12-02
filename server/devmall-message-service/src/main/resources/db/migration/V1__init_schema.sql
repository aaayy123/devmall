-- DevMall / message / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `notification` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    event_key VARCHAR(96) NOT NULL COMMENT '来源',
    type TINYINT NOT NULL CHECK (type IN (1,2,3)) COMMENT '1 订单 2 活动 3 系统',
    title VARCHAR(128) NOT NULL COMMENT '标题',
    content VARCHAR(512) NOT NULL COMMENT '脱敏摘要',
    link_path VARCHAR(255) NULL COMMENT '站内目标',
    read_at DATETIME(3) NULL COMMENT '阅读时间（UTC）',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_notification_event (user_id,event_key),
    KEY ix_notification_feed (user_id,is_deleted,create_time DESC,id DESC),
    KEY ix_notification_unread (user_id,is_deleted,read_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户通知，仅对通知接收人可见';

CREATE TABLE IF NOT EXISTS `chat_conversation` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    target_id BIGINT NOT NULL COMMENT '客服或店铺 ID',
    target_type TINYINT NOT NULL CHECK (target_type IN (1,2,3)) COMMENT '1 客服 2 商家 3 AI 入口',
    last_message_id BIGINT NULL COMMENT '最后消息',
    last_time DATETIME(3) NULL COMMENT '最后活动（UTC）',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_conversation_target (user_id,target_type,target_id),
    KEY ix_chat_home (user_id,is_deleted,last_time DESC,id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话头部，权限由会话成员决定';

CREATE TABLE IF NOT EXISTS `chat_member` (
    conversation_id BIGINT NOT NULL COMMENT '会话 ID',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    last_read_message_id BIGINT NULL COMMENT '已读游标',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 移出 1 有权访问',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (conversation_id,user_id),
    KEY ix_member_owner (user_id,status,conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话成员与单独的已读游标';

CREATE TABLE IF NOT EXISTS `chat_message` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    conversation_id BIGINT NOT NULL COMMENT '会话 ID',
    sender_id BIGINT NOT NULL COMMENT '发送人主体',
    client_message_id VARCHAR(64) NOT NULL COMMENT '客户端幂等键',
    type TINYINT NOT NULL CHECK (type IN (1,2,3,4)) COMMENT '1 文本 2 图片 3 商品 4 订单',
    content VARCHAR(2048) NULL COMMENT '已净化消息或媒体对象键',
    ref_id BIGINT NULL COMMENT '卡片关联 ID',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_chat_client_msg (conversation_id,sender_id,client_message_id),
    KEY ix_timeline (conversation_id,is_deleted,create_time DESC,id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话消息；附件只持有受控对象键';

CREATE TABLE IF NOT EXISTS `chat_quick_reply` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    shop_id BIGINT NULL COMMENT '店铺 ID，平台为空',
    title VARCHAR(64) NOT NULL COMMENT '标题',
    content VARCHAR(512) NOT NULL COMMENT '正文',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 禁用 1 启用',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_quick_scope (shop_id,status,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='客服快捷回复；平台或店铺权限控制';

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
