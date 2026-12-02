# Changelog

格式采用 Keep a Changelog，版本使用 SemVer。下列条目为拟发布，当前没有创建标签。

## [Unreleased] — 本地运行版
### Security
- 生产及未明确设为 DEV 的环境默认只允许用户名注册；已有邮箱或手机号账号继续登录。注册页面按服务端可用方式展示。

### Fixed
- 全新生产库尚无角色种子时，只要角色表可查询且 Redis 可用，健康检查即可通过。
### Added
- Spring Boot 运行包、数据库真实三角色登录与会话、商品/SKU、购物车、地址、订单快照、沙箱支付、发货和确认收货。
- 店铺上下架和聊天、收藏和通知、平台用户状态与订单查询；增加浏览器/API 端到端测试和本机启动脚本。
- Order V3__order_workflow.sql 用于跨库幂等交易工作流。
### Known issues
- 不接真实支付和退款；Spring Cloud 拆分、STOMP、秒杀交易、完整促销、Spring AI 与生产验收未完成。

## [0.2.0]
### Added
- 十个业务库的 Flyway V1/V2、开发商城数据、MySQL 自动引导和数据库验证。
### Security
- 按库区分迁移与应用账号；生产不加载种子；资源归属索引、加密字段和幂等约束。
### Known issues
- 未接入 Spring 业务接口、前端实时数据、ShardingSphere 或中间件业务链路；见数据库文档的迁移和恢复步骤。

## [0.1.0]
### Added
- 确认执行规划、版本与分支约定、代码所有者、Issue/PR 模板、CI、安全检查与发布入口。
### Security
- 增加密钥排除、提交流程和私人漏洞上报说明。
