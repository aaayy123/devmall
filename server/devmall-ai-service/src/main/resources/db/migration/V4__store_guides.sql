-- Existing imported documents retain their external source keys and do not participate in storefront Q&A.
ALTER TABLE ai_knowledge_doc
    ADD COLUMN store_topic VARCHAR(24) NULL COMMENT '店铺说明主题，外部文档为空',
    ADD COLUMN published_version BIGINT NULL COMMENT '当前公开的修订版本',
    ADD UNIQUE KEY uk_guide_owner (shop_id,store_topic),
    ADD CHECK (store_topic IS NULL OR (shop_id IS NOT NULL AND (published_version IS NULL OR published_version BETWEEN 1 AND version)));

CREATE TABLE IF NOT EXISTS `ai_guide_revision` (
    document_id BIGINT NOT NULL COMMENT '知识文档',
    revision BIGINT NOT NULL COMMENT '每次编辑、发布和撤下都增加版本',
    shop_id BIGINT NOT NULL COMMENT '自营店编号',
    actor_id BIGINT NOT NULL COMMENT '操作人',
    action_code VARCHAR(12) NOT NULL COMMENT 'DRAFT、PUBLISH 或 WITHDRAW',
    title VARCHAR(64) NOT NULL COMMENT '对客说明标题',
    body VARCHAR(480) NOT NULL COMMENT '纯文本说明',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '修订时间（UTC）',
    PRIMARY KEY (document_id,revision),
    KEY ix_guide_store (shop_id,document_id,revision DESC),
    CHECK (revision > 0 AND action_code IN ('DRAFT','PUBLISH','WITHDRAW'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='店铺说明不可变版本与发布审计';

ALTER TABLE ai_feedback
    ADD COLUMN shop_id BIGINT NULL COMMENT '评价时的店铺，旧记录不参与店铺统计',
    ADD KEY ix_feedback_shop_time (shop_id,update_time,rating,reason_code);
