-- 仅 DEV，禁止加入生产扫描位置。
SET SESSION time_zone = '+00:00';
START TRANSACTION;
INSERT INTO notification (id,user_id,event_key,type,title,content,link_path) VALUES
(890000000000000001,810000000000000001,'fixture.welcome',3,'欢迎使用 DevMall','浏览商城并发现精选好物','/#catalog') ON DUPLICATE KEY UPDATE id=id;
INSERT INTO chat_conversation (id,user_id,target_id,target_type) VALUES
(890000000000000002,810000000000000001,820000000000000001,2) ON DUPLICATE KEY UPDATE id=id;
INSERT INTO chat_member (conversation_id,user_id,status) VALUES
(890000000000000002,810000000000000001,1),(890000000000000002,810000000000000002,1) ON DUPLICATE KEY UPDATE user_id=user_id;
COMMIT;
