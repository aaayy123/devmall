-- DevMall / ai / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `ai_chat_session` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    title VARCHAR(120) NOT NULL COMMENT '脱敏会话标题',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 归档 1 启用',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_ai_session_owner (user_id,is_deleted,update_time DESC,id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 用户会话';

CREATE TABLE IF NOT EXISTS `ai_chat_message` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    session_id BIGINT NOT NULL COMMENT '会话 ID',
    message_role TINYINT NOT NULL CHECK (message_role IN (1,2,3)) COMMENT '1 用户 2 助手 3 工具结果',
    content_cipher VARBINARY(2048) NOT NULL COMMENT '已脱敏内容的 AEAD 密文',
    key_version VARCHAR(32) NOT NULL COMMENT '密钥版本',
    token_count BIGINT NOT NULL CHECK (token_count BETWEEN 0 AND 1000000) COMMENT '消息 token 数',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_ai_message_owner (user_id,session_id,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话消息仅保存加密后的允许留存部分';

CREATE TABLE IF NOT EXISTS `ai_knowledge_doc` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    shop_id BIGINT NULL COMMENT '租户范围，平台为空',
    source_key VARCHAR(255) NOT NULL COMMENT '允许访问的对象键',
    content_hash BINARY(32) NOT NULL COMMENT '正文摘要',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 待索引 1 可检索 2 下线',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_knowledge_scope (shop_id,status,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识文档目录；正文与向量在受控存储';

CREATE TABLE IF NOT EXISTS `ai_call_log` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    session_id BIGINT NOT NULL COMMENT '会话 ID',
    model_code VARCHAR(64) NOT NULL COMMENT '模型标识',
    input_tokens BIGINT NOT NULL CHECK (input_tokens BETWEEN 0 AND 1000000) COMMENT '输入 token',
    output_tokens BIGINT NOT NULL CHECK (output_tokens BETWEEN 0 AND 1000000) COMMENT '输出 token',
    elapsed_ms BIGINT NOT NULL CHECK (elapsed_ms BETWEEN 0 AND 9000000000000000) COMMENT '调用耗时',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 超时 1 成功 2 失败',
    trace_id VARCHAR(64) NOT NULL COMMENT '请求追踪标识',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_trace (trace_id),
    KEY ix_ai_usage (user_id,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 调用计量与审计，不保存提示词';

CREATE TABLE IF NOT EXISTS `ai_daily_quota` (
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    quota_day DATE NOT NULL COMMENT 'UTC 配额日',
    used_tokens BIGINT NOT NULL CHECK (used_tokens BETWEEN 0 AND 9000000000000000) COMMENT '已计量',
    reserved_tokens BIGINT NOT NULL CHECK (reserved_tokens BETWEEN 0 AND 9000000000000000) COMMENT '预占量',
    limit_tokens BIGINT NOT NULL CHECK (limit_tokens BETWEEN 0 AND 9000000000000000) COMMENT '额度',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (user_id,quota_day),
    CHECK (used_tokens + reserved_tokens <= limit_tokens)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='按 UTC 日期原子扣减用户额度';

CREATE TABLE IF NOT EXISTS `ai_feedback` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    message_id BIGINT NOT NULL COMMENT '回复 ID',
    rating TINYINT NOT NULL CHECK (rating IN (1,2)) COMMENT '1 有用 2 无用',
    reason_code VARCHAR(48) NULL COMMENT '反馈分类',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_feedback (user_id,message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户评价自己的助手回复';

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
