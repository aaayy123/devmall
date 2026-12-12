-- DevMall / user / V4。只保留用户、商品与规格标识和浏览时间，不存搜索、对话、页面内容。
SET SESSION time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS user_recent_view (
    user_id BIGINT NOT NULL CHECK (user_id > 0) COMMENT '当前用户',
    product_id BIGINT NOT NULL CHECK (product_id > 0) COMMENT '商品 ID',
    sku_id BIGINT NOT NULL CHECK (sku_id > 0) COMMENT '实际浏览的规格 ID',
    viewed_at DATETIME(6) NOT NULL COMMENT '最近浏览时间（UTC）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次记录时间 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间 UTC',
    PRIMARY KEY (user_id,product_id,sku_id),
    KEY ix_recent_view_owner (user_id,viewed_at,sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='每个顾客最近浏览的十个规格';

CREATE TABLE IF NOT EXISTS user_recent_preference (
    user_id BIGINT NOT NULL CHECK (user_id > 0) COMMENT '当前用户',
    enabled TINYINT NOT NULL CHECK (enabled IN (0,1)) COMMENT '是否继续记录浏览',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间 UTC',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间 UTC',
    PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='浏览记录设置，独立于清空操作';
