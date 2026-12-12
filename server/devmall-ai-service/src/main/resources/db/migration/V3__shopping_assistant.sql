-- Existing imported conversations remain separate from the customer's storefront assistant.
ALTER TABLE ai_chat_session
    ADD COLUMN assistant_owner BIGINT NULL,
    ADD UNIQUE KEY uk_assistant_owner (assistant_owner),
    ADD CHECK (assistant_owner IS NULL OR user_id=assistant_owner);

ALTER TABLE ai_chat_message
    MODIFY COLUMN content_cipher VARBINARY(16384) NOT NULL COMMENT '加密后的脱敏问题或带商品卡片的答复',
    ADD COLUMN request_key BINARY(32) NULL,
    ADD COLUMN request_hash BINARY(32) NULL,
    ADD UNIQUE KEY uk_assistant_retry (user_id,request_key,message_role),
    ADD KEY ix_assistant_recent (user_id,session_id,message_role,id DESC);

ALTER TABLE ai_daily_quota ADD COLUMN assistant_requests INT NOT NULL DEFAULT 0 CHECK (assistant_requests >= 0);
