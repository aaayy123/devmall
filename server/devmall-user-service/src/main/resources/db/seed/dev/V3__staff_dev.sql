-- DEV only: internal accounts, not external merchants.
START TRANSACTION;
INSERT INTO role(id,code,name) VALUES
 (810000000000001004,'OPERATOR','运营'),(810000000000001005,'SUPPORT','客服') ON DUPLICATE KEY UPDATE id=id;
INSERT INTO user(id,username,password_hash,nickname,status,token_version) VALUES
 (810000000000000004,'dev-operator','$2b$12$6zEr8y6oNDEwGX7Fh76pYOVXmUZ5Ce8hvNNcQqlJgiqEGdJi7xW3K','开发运营',1,0),
 (810000000000000005,'dev-support','$2b$12$BkkLFoVzX7b52W4qT89Loe5mnv7NgT/zEe1EjF/.r6AV92G35YblK','开发客服',1,0) ON DUPLICATE KEY UPDATE id=id;
INSERT INTO user_role(user_id,role_id)
 SELECT 810000000000000004,id FROM role WHERE code='OPERATOR' ON DUPLICATE KEY UPDATE user_id=user_id;
INSERT INTO user_role(user_id,role_id)
 SELECT 810000000000000005,id FROM role WHERE code='SUPPORT' ON DUPLICATE KEY UPDATE user_id=user_id;
COMMIT;
