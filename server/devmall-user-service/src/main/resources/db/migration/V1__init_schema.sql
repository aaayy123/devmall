-- DevMall / user / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `user` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    username VARCHAR(64) COLLATE utf8mb4_0900_as_cs NOT NULL COMMENT 'NFKC + 小写规范化用户名',
    password_hash CHAR(60) CHARACTER SET ascii NOT NULL COMMENT 'BCrypt 哈希',
    nickname VARCHAR(64) NOT NULL COMMENT '昵称',
    phone_cipher VARBINARY(2048) NULL COMMENT '手机的 AEAD 密文',
    phone_lookup BINARY(32) NULL COMMENT '手机号查找 HMAC',
    email_cipher VARBINARY(2048) NULL COMMENT '邮箱的 AEAD 密文',
    email_lookup BINARY(32) NULL COMMENT '邮箱查找 HMAC',
    key_version VARCHAR(32) NULL COMMENT '个人资料密钥版本',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 禁用 1 正常 2 注销',
    token_version BIGINT NOT NULL CHECK (token_version BETWEEN 0 AND 9000000000000000) COMMENT '会话令牌版本',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    UNIQUE KEY uk_phone (phone_lookup),
    UNIQUE KEY uk_email (email_lookup),
    CHECK ((phone_cipher IS NULL) = (phone_lookup IS NULL)),
    CHECK ((email_cipher IS NULL) = (email_lookup IS NULL)),
    CHECK ((phone_cipher IS NULL AND email_cipher IS NULL) OR key_version IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户与认证主体';

CREATE TABLE IF NOT EXISTS `user_address` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    receiver_cipher VARBINARY(2048) NOT NULL COMMENT '收件人的 AEAD 密文',
    phone_cipher VARBINARY(2048) NOT NULL COMMENT '联系方式的 AEAD 密文',
    address_cipher VARBINARY(2048) NOT NULL COMMENT '详细地址的 AEAD 密文',
    key_version VARCHAR(32) NOT NULL COMMENT '密钥版本',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_address_owner (user_id,is_deleted,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='个人地址，仅允许按认证主体访问';

CREATE TABLE IF NOT EXISTS `user_address_preference` (
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    address_id BIGINT NOT NULL COMMENT '同用户地址 ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='每个账号唯一默认地址映射';

CREATE TABLE IF NOT EXISTS `user_favorite` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    product_id BIGINT NOT NULL COMMENT '商品 ID',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_favorite (user_id,product_id),
    KEY ix_favorite_feed (user_id,is_deleted,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商品收藏';

CREATE TABLE IF NOT EXISTS `user_login_log` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NULL COMMENT '用户 ID，不存在时为空',
    ip_hash BINARY(32) NOT NULL COMMENT '来源 IP HMAC',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 失败 1 成功',
    reason_code VARCHAR(32) NOT NULL COMMENT '内部原因编码',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_login_time (user_id,create_time,id),
    KEY ix_ip_time (ip_hash,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录审计，不存储原始 IP 或口令';

CREATE TABLE IF NOT EXISTS `role` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    code VARCHAR(48) NOT NULL COMMENT '角色编码',
    name VARCHAR(80) NOT NULL COMMENT '角色显示名',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色目录';

CREATE TABLE IF NOT EXISTS `permission` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    code VARCHAR(80) NOT NULL COMMENT '权限编码',
    name VARCHAR(80) NOT NULL COMMENT '权限显示名',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_permission_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权限目录';

CREATE TABLE IF NOT EXISTS `user_role` (
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    role_id BIGINT NOT NULL COMMENT '角色 ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (user_id,role_id),
    KEY ix_role_members (role_id,user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关联';

CREATE TABLE IF NOT EXISTS `role_permission` (
    role_id BIGINT NOT NULL COMMENT '角色 ID',
    permission_id BIGINT NOT NULL COMMENT '权限 ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (role_id,permission_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限关联';

CREATE TABLE IF NOT EXISTS `refresh_token` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    family_id BIGINT NOT NULL COMMENT '会话链 ID',
    parent_id BIGINT NULL COMMENT '父令牌 ID',
    token_hash BINARY(32) NOT NULL COMMENT '不可逆令牌摘要',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 可使用 1 已使用 2 撤销',
    expires_at DATETIME(3) NOT NULL COMMENT '到期时间（UTC）',
    used_at DATETIME(3) NULL COMMENT '消费时间（UTC）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_digest (token_hash),
    UNIQUE KEY uk_refresh_parent (parent_id),
    KEY ix_refresh_family (user_id,family_id,status),
    KEY ix_refresh_expiry (expires_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='单次轮换的刷新令牌，仅保存摘要';

CREATE TABLE IF NOT EXISTS `refresh_token_family` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    user_id BIGINT NOT NULL COMMENT '认证上下文用户 ID',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 正常 1 已撤销',
    expires_at DATETIME(3) NOT NULL COMMENT '会话链最晚到期（UTC）',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_family_owner (user_id,status,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='刷新会话链，与主体版本共同校验';

CREATE TABLE IF NOT EXISTS `admin_audit_log` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    actor_user_id BIGINT NOT NULL COMMENT '管理员认证主体',
    action VARCHAR(80) NOT NULL COMMENT '操作代码',
    resource_type VARCHAR(48) NOT NULL COMMENT '资源类型',
    resource_id BIGINT NULL COMMENT '目标资源 ID',
    trace_id VARCHAR(64) NOT NULL COMMENT '关联请求',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 失败 1 成功',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_audit_actor (actor_user_id,create_time,id),
    KEY ix_audit_target (resource_type,resource_id,create_time,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理员操作审计，严格脱敏';

CREATE TABLE IF NOT EXISTS `risk_denylist` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    dimension VARCHAR(24) NOT NULL COMMENT '用户或 IP 等维度',
    subject_hash BINARY(32) NOT NULL COMMENT '主体 HMAC',
    expires_at DATETIME(3) NOT NULL COMMENT '到期（UTC）',
    reason_code VARCHAR(48) NOT NULL COMMENT '原因码',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_deny_subject (dimension,subject_hash),
    KEY ix_deny_expiry (expires_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='风控拒绝名单：仅保存摘要';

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
