# DevMall · 第零步现状盘点

- 启动时间：2026-12-02T17:18:12Z（北京时间 2026-12-03 01:18）。
- 对比基线：远程 `main` 仅有提交 `d7ddcd3`，只跟踪 README；审计对象是工作区实际运行的代码，不是远程 README 快照。223 项初始改动已保存到本地 stash `d3ca8a6` 并以 apply 恢复，stash 保留。
- 本轮不拆架构、不改现有 API 契约、不导入第三方源码。当前金额为整数分；成功响应为具体 JSON，错误含 `code`；商品/订单列表用游标，**尚非**统一响应包或页码分页。变更应做向后兼容评估，不直接改现有客户端协议。

## 环境与实测

| 项目 | 实测 |
|---|---|
| 工具 | Git、Maven 3.9.12、Node 24.16.0、pnpm 12.14.0 可用。默认 PATH 的 Java 为 8，后端构建显式使用本机 JDK 21.0.2。缺少 `gh`、Docker Compose、Gitleaks 可执行程序。 |
| 远程 | 配置的旧本机代理不可用；单命令清除代理后，`git ls-remote --exit-code origin refs/heads/main` 和 `git fetch --no-tags origin main` 已成功。没有修改 Git 配置或仓库设置。 |
| 后端 | `mvn -B -f server/pom.xml verify`：BUILD SUCCESS。12 项 JUnit，覆盖率：行 59/1097（5.38%）、分支 42/627（6.70%）。不把独立脚本累计当作 JVM 覆盖率。 |
| 前端 | `pnpm --dir mall-web lint`、`pnpm --dir mall-web build`（含 vue-tsc）均返回 0。 |
| Actions 语法 | actionlint 对现有 workflow 文件返回 0；不等同云端 CI 通过。 |
| 运行 | 当前本地 API 与前端代理的 `/api/v1/health` 均为 HTTP 200/UP。账号与购物浏览器回归有前一轮真实验收记录。 |
| 数据库 / Compose | 原生 MySQL 8.0.45 上已用空白 DEV schema 前缀执行 27 项迁移、重跑 0 项、校验 10 域；PROD 和数据库测试见 [进度账本](PROGRESS.md)。Docker Compose 未运行，不计通过。 |

## 目录和模块

| 位置 | 当前形态 |
|---|---|
| `mall-web/` | Vue 3 / TypeScript / Pinia / Element Plus / Less / Axios；桌面端页面。 |
| `server/mall-service/` | 唯一 Java 运行模块：Spring Boot、Controller → Service/Impl → MyBatis-Plus XML；MySQL 多域连接、Redis 会话和限流。 |
| `server/devmall-*-service/` | 10 个数据库域（user、product、stock、cart、order、payment、promotion、search、message、ai），目录是 Flyway 资源，不是独立进程。 |
| `deploy/`、`scripts/` | Compose、DB 初始化、回归与并发脚本；`deploy/db/runner` 是独立 Maven 迁移工具。 |
| `.github/` | Java、前端、数据库、提交格式、安全与发布工作流在工作区存在，初始远程 main 没有它们。 |

## 前端体验和数据流

| 功能 | 完成度 | 数据源与缺口 |
|---|---|---|
| 首页、分类、商品详情/SKU、筛选、搜索 | ✅ | `/catalog`、`/catalog/products`、热词接口；图片用内置演示素材，分类/搜索来自 DB。 |
| 游客与登录购物车、选择、合并 | ✅ | 真实购物车 API；游客车设计上用 localStorage，不冒充已落库。 |
| 注册/登录、资料、改密、角色 | ⚠️ | 邮箱/手机号/用户名接真实后端；邮箱/手机号未验证所有权，不做找回密码；旧商家仅兼容开关。 |
| 地址、下单、支付、订单详情、运营发货、收货 | ✅ | 真实订单/库存/地址 API；只验收沙箱支付，不扣款，不代表生产结算。 |
| 管理商品、订单、用户角色 | ⚠️ | 上下架、查单、运营发货、封禁和角色指派可用；缺商品/SKU 完整维护、退款等。 |
| 消息、收藏、客服聊天 | ⚠️ | 真实 REST 数据；没有 WebSocket/实时客服、部分运营通知规则。 |
| 秒杀、促销 | ⚠️ | 场次和展示数据真实；秒杀交易链、优惠券前后端联调未完成。 |
| 物流、评价、售后、AI | ❌ | 未达到可交付闭环；AI 有表和 DEV 种子，不提供 AI API/模型服务。 |
| 首页活动视觉/演示海报 | 🎭 | 内置素材；不要据此视为运营活动后台。 |

组件/Store 中的 HTTP 统一用 `mall-web/src/api/http.ts` 的 Axios 客户端（部分页面直接调用共享客户端，没有完整的领域 API 模块拆分）；检查未见一键全局 Mock 开关。localStorage 另存游客车、主题、公告、搜索历史；sessionStorage 存结账幂等键，不存登录 token。保留的 `demo*` 命名不是内存模拟业务库。

## 后端接口清单（统一前缀 /api/v1）

| Controller / 数量 | 已实现分组 | 缺口 |
|---|---|---|
| Account，15 | `auth/{login,register,refresh,logout}`，`account`/password，`addresses`，`admin/users` 状态/角色 | 邮箱/短信产权、找回密码、生产管理员引导 |
| Catalog，18 | health，catalog/products，search/hot，flash-sales，cart/merge/items/selection，admin/shops/overview，merchant/operations 产品及可见性 | 产品/SKU 写入、搜索服务、活动交易 |
| Order，13 | orders 提交/查询/history/pay/cancel/receive，merchant/operations/support/admin 订单，运营发货 | 真实支付/退款、自动收货和物流、贯通 MQ |
| Message，11 | shop-chat、merchant/support/chat、notifications/read、favorites | STOMP、文件消息、售后系统 |

表和迁移以 [数据库设计](database.md) 与 [数据库边界 ADR](adr/0001-database-boundaries.md) 为准。交易表采用固定分桶和多域补偿；外部网关、Seata、MQ 等不应在交付中宣称已投产。授权、幂等和边界脚本已存在，单元覆盖率仍很低。

## 风险

| 级别 | 内容 | 验收方向 |
|---|---|---|
| 致命 | 首次盘点远程没有可构建源码和 CI；不能从 main 拉起当前应用。 | 分支交付经过检查的源码/CI，PR 必需检查通过后才合并。 |
| 高 | 联系方式未验证所有权但当前可用来注册密码账号；生产不能把该能力当作已验证邮箱/手机号。 | 默认生产拒绝未验证的联系方式注册；后续补验证码、反滥用和验证留痕。 |
| 高 | 订单补偿、支付和会话分支的 Java 自动覆盖率不足；真实回调网关未接。 | 完成自营运行端到端与事务边界回归，不将沙箱当生产。 |
| 中 | 部分 CI 沿用 legacy 商家模式，未覆盖新注册方式/自营联调；本机不能运行 Compose。 | 自营路径作为 CI 门槛，保留独立 legacy 兼容测试与云端 Compose 验证。 |
| 中 | 商品和榜单规模增大时可能有查询放大；现有压测多是小样本或限流口。 | 用固定数据集测 SQL 数、P95/P99、真实并发和限流边界。 |
| 中 | 统一 API 封装、P0 后台 CRUD、可恢复任务和审计范围待补。 | 优先兼容迁移或 ADR，不做一次性全局替换。 |
| 低 | 规划、旧验证快照和真实运行版本说法不同。 | README 明确本次 JDK / Vue / MySQL 及模块边界；本地记录与仓库文档分开。 |
