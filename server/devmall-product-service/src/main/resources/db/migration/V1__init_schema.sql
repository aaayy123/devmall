-- DevMall / product / V1。已发布后只新增迁移。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS `shop` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    owner_user_id BIGINT NOT NULL COMMENT '商家认证主体',
    name VARCHAR(128) NOT NULL COMMENT '店铺名',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 停业 1 营业 2 封禁',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_shop_owner (owner_user_id,is_deleted,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='店铺与商家归属';

CREATE TABLE IF NOT EXISTS `category` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    parent_id BIGINT NULL COMMENT '上级分类，根节点为空',
    name VARCHAR(80) NOT NULL COMMENT '分类名',
    sort_no BIGINT NOT NULL CHECK (sort_no BETWEEN 0 AND 9000000000000000) COMMENT '展示序号',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 隐藏 1 展示',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_category_parent (parent_id,status,is_deleted,sort_no,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='多级商品分类';

CREATE TABLE IF NOT EXISTS `brand` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    name VARCHAR(80) NOT NULL COMMENT '品牌名',
    logo_path VARCHAR(255) NULL COMMENT '站内素材路径',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_brand (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商品品牌';

CREATE TABLE IF NOT EXISTS `product` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    shop_id BIGINT NOT NULL COMMENT '店铺 ID',
    category_id BIGINT NOT NULL COMMENT '二级分类 ID',
    brand_id BIGINT NULL COMMENT '品牌 ID',
    name VARCHAR(128) NOT NULL COMMENT '商品名',
    summary VARCHAR(255) NOT NULL COMMENT '商品简介',
    display_price BIGINT NOT NULL CHECK (display_price BETWEEN 0 AND 9000000000000000) COMMENT '最低展示价（分）',
    status TINYINT NOT NULL CHECK (status IN (0,1,2)) COMMENT '0 草稿 1 上架 2 下架',
    published_at DATETIME(3) NULL COMMENT '上架时间（UTC）',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_browse (category_id,status,is_deleted,published_at DESC,id DESC),
    KEY ix_new_arrivals (status,is_deleted,published_at DESC,id DESC),
    KEY ix_shop_items (shop_id,is_deleted,update_time DESC,id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SPU 商品';

CREATE TABLE IF NOT EXISTS `product_sku` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    product_id BIGINT NOT NULL COMMENT '商品 ID',
    sku_code VARCHAR(64) NOT NULL COMMENT 'SKU 唯一编码',
    spec_label VARCHAR(128) NOT NULL COMMENT '规格展示',
    sale_price BIGINT NOT NULL CHECK (sale_price BETWEEN 0 AND 9000000000000000) COMMENT '销售价（分）',
    list_price BIGINT NOT NULL CHECK (list_price BETWEEN 0 AND 9000000000000000) COMMENT '划线价（分）',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 禁售 1 可售',
    is_deleted TINYINT NOT NULL DEFAULT 0 CHECK (is_deleted IN (0,1)) COMMENT '逻辑删除标记',
    version BIGINT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sku_code (sku_code),
    KEY ix_sku_spu (product_id,status,is_deleted,id),
    CHECK (list_price >= sale_price)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SKU 与销售价格；库存由库存服务维护';

CREATE TABLE IF NOT EXISTS `product_spec` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    product_id BIGINT NOT NULL COMMENT '商品 ID',
    spec_name VARCHAR(64) NOT NULL COMMENT '规格名称',
    option_value VARCHAR(80) NOT NULL COMMENT '规格值',
    sort_no BIGINT NOT NULL CHECK (sort_no BETWEEN 0 AND 9000000000000000) COMMENT '显示顺序',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_spec_option (product_id,spec_name,option_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商品可选规格项';

CREATE TABLE IF NOT EXISTS `product_image` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    product_id BIGINT NOT NULL COMMENT '商品 ID',
    image_path VARCHAR(255) NOT NULL COMMENT '站内素材路径',
    sort_no BIGINT NOT NULL CHECK (sort_no BETWEEN 0 AND 9000000000000000) COMMENT '显示顺序',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_image_order (product_id,sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商品图与封面';

CREATE TABLE IF NOT EXISTS `banner` (
    id BIGINT NOT NULL COMMENT '雪花主键',
    title VARCHAR(128) NOT NULL COMMENT '标题',
    subtitle VARCHAR(255) NOT NULL COMMENT '副标题',
    image_path VARCHAR(255) NOT NULL COMMENT '站内素材路径',
    link_path VARCHAR(255) NOT NULL COMMENT '站内跳转路径',
    sort_no BIGINT NOT NULL CHECK (sort_no BETWEEN 0 AND 9000000000000000) COMMENT '显示顺序',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '0 停用 1 启用',
    starts_at DATETIME(3) NOT NULL COMMENT '显示开始（UTC）',
    ends_at DATETIME(3) NOT NULL COMMENT '显示结束（UTC）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    KEY ix_visible_banner (status,sort_no,id),
    CHECK (ends_at > starts_at),
    CHECK (LEFT(link_path,1) = '/' AND LEFT(link_path,2) <> '//')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商场首页轮播素材';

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
