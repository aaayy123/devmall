-- 仅 DEV，禁止加入生产扫描位置。
SET SESSION time_zone = '+00:00';
START TRANSACTION;
-- DEV 不灌入交易、收件资料或定时任务。
DO 0;
COMMIT;
