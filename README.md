# DevMall

桌面商城前端（顾客、商家、超级管理员）及分阶段建设的 Spring Cloud 后端。本地运行版已接通 Vue、Spring Boot、MySQL 和 Redis；支付为开发沙箱，不扣款。

- `mall-web/`：Vue 前端；Node 24.12+，pnpm 版本由 package.json 锁定。
- `server/`：Spring Boot 运行包与分域 Flyway；JDK 21、Maven 3.9+、MySQL 8。
- `deploy/`、`scripts/`：数据库引导、Compose、迁移与验证。
- `docs/`：[规划](docs/PLAN.md)、[仓库初始化](docs/repository-bootstrap.md)、[数据库设计/启动/测试账号](docs/database.md)、[发布交付](docs/releases.md)。

首次启动与开发账号见 [本地运行指南](docs/runtime.md)。业务范围见 [自营功能](docs/self-operated.md)，代码组织见 [后端分层](docs/backend-structure.md)。

单独启动前端：`pnpm --dir mall-web install --frozen-lockfile`、`pnpm --dir mall-web dev`。
检查：`pnpm --dir mall-web lint`、`pnpm --dir mall-web build`。数据库启动、开发测试账号和故障排查见数据库文档。

维护入口：[现状审计](docs/AUDIT.md) · [待办队列](docs/BACKLOG.md) · [迭代进度](docs/PROGRESS.md)。
