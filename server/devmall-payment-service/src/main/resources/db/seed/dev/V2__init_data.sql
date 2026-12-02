-- 仅 DEV，禁止加入生产扫描位置。
SET SESSION time_zone = '+00:00';
START TRANSACTION;
-- 本环境不构造支付或退款回调。
DO 0;
COMMIT;
