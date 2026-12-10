ALTER TABLE category ADD COLUMN version BIGINT NOT NULL DEFAULT 0 COMMENT '分类编辑版本';

ALTER TABLE brand
    ADD COLUMN status TINYINT NOT NULL DEFAULT 1 CHECK (status IN (0,1)) COMMENT '0 停用 1 启用',
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0 COMMENT '品牌编辑版本';

CREATE TABLE IF NOT EXISTS catalog_taxonomy_audit (
    kind VARCHAR(10) NOT NULL CHECK (kind IN ('CATEGORY','BRAND')) COMMENT '词条类型',
    taxon_id BIGINT NOT NULL COMMENT '分类或品牌编号',
    version BIGINT NOT NULL COMMENT '保存后的版本，创建为 0',
    shop_id BIGINT NOT NULL COMMENT '操作时的自营店',
    actor_id BIGINT NOT NULL COMMENT '认证操作者',
    parent_id BIGINT NULL COMMENT '分类的一级分类编号',
    name VARCHAR(80) NOT NULL COMMENT '保存后的名称',
    sort_no BIGINT NOT NULL COMMENT '保存后的展示顺序',
    status TINYINT NOT NULL CHECK (status IN (0,1)) COMMENT '保存后的启停状态',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '保存时间 UTC',
    PRIMARY KEY (kind,taxon_id,version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分类和品牌修改流水';
