-- 仅 DEV，禁止加入生产扫描位置。
SET SESSION time_zone = '+00:00';
START TRANSACTION;
-- DEV 不预填 AI 对话、提示词或调用数据。
DO 0;
COMMIT;
