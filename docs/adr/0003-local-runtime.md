# ADR 0003 · 可验证的本地联调运行时

优先跑通规划书 v1.0 的主购物路径。新增 Spring Boot 3 / Java 21 的 mall-service 运行包，在同进程内用独立 DB 账号、连接池及事务保持阶段 2 域边界，不做跨库 SQL JOIN，也不在本地事务中调用其他域。浏览器只访问 /api/v1。按店铺分别下单。支付为显式启用的开发沙箱，不调用外部渠道。

这是本地联调交付，不把一个进程称为完整 Spring Cloud 部署。生产仍需独立 gateway、服务拆分、Nacos、ShardingSphere、RocketMQ 等验收，真实支付另外需商户密钥、签名证书和回调域名。运行包使用参数绑定的 Spring JDBC 显式实现 SQL 与边界；尚未接入规划中的 MyBatis-Plus。
