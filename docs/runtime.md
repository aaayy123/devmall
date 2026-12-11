# DevMall 本地联调运行版

本版将原有 Vue 界面从浏览器模拟数据接到 Java 21 / Spring Boot 3、MySQL 8、Redis。当前默认自营：匿名浏览 / 本地加购 → 登录合并 → 地址和提交订单 → 开发沙箱支付 → 运营发货 → 顾客确认收货 → 管理员查单。数据库中的下单和支付状态是真实持久化的；**沙箱不产生真实交易或扣款**。现有样式、页面结构和三端路由保留，账号角色由服务端决定。

## 本机启动（Windows PowerShell）

准备本机 MySQL 8、Redis、Python、Node、pnpm、Maven 和 JDK 21。第一次启动或数据库版本升级时，`-Step up` 会先运行 Flyway，自动建库、建表、授权并写入 DEV 种子，成功后再启动 API。再次执行会校验迁移历史。未设置 `MYSQL_ROOT_PASSWORD` 时，脚本会交互询问 MySQL 管理员密码。API 使用各库的应用账号。

```powershell
# 项目根目录；首次可传 -DatabasePort、-RedisPort、-DatabasePrefix 创建配置。
.\scripts\run-local.ps1 -Step up

# 另一个终端启动 Vue（默认端口 5173），代理至本机 API。
.\scripts\run-local.ps1 -Step web
```

`-Step init` 只建库或升级，`-Step api` 启动已有库的 API，`-Step validate` 使用迁移账号校验各库已应用的 Flyway 版本和校验和。校验无需 MySQL 管理员密码。首次初始化会生成忽略提交的 `.env`。连接另一个实例时，可以用 `-EnvFile` 指定独立的配置文件。

Maven 已安装但未加入 `PATH` 时，传入 `-MavenPath` 指向现有的 `mvn.cmd`，例如 IntelliJ IDEA 自带的 Maven。要复用现有依赖缓存，用 `-MavenRepository` 指定目录。首次初始化默认连接 MySQL `127.0.0.1:3306` 和 Redis `127.0.0.1:6379`，并创建 `devmall_*` 库。默认 API 在 `127.0.0.1:8080`，`/api/v1/health` 检查 MySQL 用户库和 Redis。

Docker 本地选项：`python scripts/db_env.py --out .env.compose` → `docker compose --env-file .env.compose -f deploy/compose.yaml --profile runtime up -d --build`。迁移容器成功后才启动 API；配置仅供本地开发。

| DEV 用户名 | 密码 | 登录去向 |
|---|---|---|
| dev-buyer | DevBuyer-2026! | 商城首页（受保护的页面可返回） |
| dev-operator | DevOperator-2026! | 自营运营工作台 |
| dev-support | DevSupport-2026! | 平台客服工作台 |
| dev-admin | DevAdmin-2026! | 超级管理员后台 |

上述口令是公开开发夹具，不进入前端生产 bundle，也不被 PROD Flyway 导入。注册页可切换「邮箱注册 / 手机号注册」，只填写一种；手机号为中国大陆 11 位号码（可带 `+86`）。只校验格式，当前不发短信或邮件，不作为账户归属证明或找回密码渠道。已有用户名以及上表的 DEV 账号仍可登录。新注册只创建顾客；超级管理员登录后在「用户管理 → 角色分配」授予运营/客服或恢复顾客，修改会撤销对方原有会话。公开注册和普通角色不能创建超级管理员。若从旧前端升级，不会导入 localStorage 模拟购物车、订单和账户。

## API 与资源归属

均在 /api/v1。Bearer Access Token 只存在浏览器内存，Refresh 使用 HttpOnly/SameSite Cookie；改密、管理员封禁和旧 Refresh 复用撤销会话。普通页面不记令牌。公网配置需要 HTTPS 和明确 CORS 源。

| 功能 | 方法和路径 | 归属检查 |
|---|---|---|
| 登录、注册、刷新、登出 | POST /auth/{login,register,refresh,logout} | 刷新摘要关联会话链、限流分区、SameSite/Origin/自定义请求头 |
| 资料与密码 | GET/PATCH /account；POST /account/password | 当前 JWT 主体；资料表单用 Element Plus；邮箱/手机号只返回脱敏值。改密校验版本并撤销会话链 |
| 地址 | GET/POST /addresses，DELETE /addresses/{id} | user_id+id；AES-GCM 密文，只返回遮罩 |
| 商品、搜索联想、热词和活动 | GET /catalog?q=、/catalog/products/{id}、/search/hot、/flash-sales | 公共仅上架商品、开放店铺；秒杀目前只展示场次 |
| 自营商品草稿 | POST /operations/products/drafts | 仅运营和超级管理员；JWT 决定操作者，服务决定店铺。创建商品、禁售 SKU 和审计记录同事务，审计表对应用仅可读写入，不可改删；不初始化库存，不开放草稿上架。 |
| 草稿规格初始库存 | GET /operations/products/{id}/draft-inventory；POST /operations/products/{id}/draft-inventory/{sku} | 仅运营和超级管理员，限定有效自营店的未上架商品及其禁售 SKU。首次库存和只追加流水在库存库同事务写入；同主体、键与数量重试返回原结果。库存数量为 1–100,000；不会使商品上架。 |
| 首次发布商品 | POST /operations/products/{id}/publish | 运营或超管，自营店所有有效草稿规格均已初始化且可售余额大于零。检查库存后，商品库事务复核规格清单、启用规格、上架商品并写只追加流水。重放首次回执不会把已下架商品重新上架。 |
| 运营商品列表（旧客户端） | GET /operations/products?status= | 仅自营店，可按草稿(0)、已上架(1)、已下架(2)筛选；仍返回最多 100 条的数组。 |
| 运营商品分页 | GET /operations/products/page?status=&keyword=&categoryId=&brandId=&page=&size= | 运营和超管可按状态、名称、分类或品牌筛选自营商品，停用词条仍可查关联商品。返回 `list,total,page,size`，默认 24 条，最多 50 条。偏移限制为 5000，超过最后一页的有效查询会回到最后一页。 |
| 运营商品编辑 | GET/PUT /operations/products/{id}/editor | 运营和超管可编辑名称、简介、分类、品牌及规格价格。草稿可修改规格名称和添加规格，合计最多 30 个。新增规格保存后，逐个设置初始库存才能发布。读取用 `afterSku` 加载后续规格，保存提交读取到的商品版本。旧版本返回 409，成功变更写入审计流水。 |
| 运营库存补货 | GET /operations/products/{id}/inventory，GET/POST /operations/products/{id}/inventory/{sku}/restocks | 运营和超管可为已发布的自营规格补货，每次 1–100,000 件，填写补货原因。库存余额与流水同事务保存，原预留量和已售量保持不变。相同请求可用原幂等键重试。 |
| 导出补货流水 | GET /operations/products/{id}/inventory/{sku}/restocks/export | 导出所选自营规格最近 500 条记录，包含流水号、操作人、UTC 时间、数量与原因。CSV 中的编号按文本输出，补货原因会做公式转义。 |
| 运营盘点调整 | GET/POST /operations/products/{id}/inventory/{sku}/adjustments | 按所选规格查询流水或提交盘点差异。`quantity` 为非零整数，绝对值最多 100,000，`availableBefore` 为页面读到的可售量。库存变化时返回冲突，刷新后核对差异再提交。沿用补货接口的幂等请求头。 |
| 导出盘点流水 | GET /operations/products/{id}/inventory/{sku}/adjustments/export | 导出所选自营规格最近 500 条盘点记录，包括盘点差异、调整前后可售量、原因、操作人及 UTC 时间。 |
| 运营分类与品牌 | GET /operations/taxonomy/options，GET/POST /operations/taxonomy/{kind}，PUT /operations/taxonomy/{kind}/{id} | `kind` 为 `categories` 或 `brands`。运营和超管可按名称分页查看、新增、改名和启停。新增二级分类需要启用的一级分类，更新需要当前版本。草稿接口接受启用品牌的可选 `brandId`。 |
| 分类与品牌修改记录 | GET /operations/taxonomy/{kind}/{id}/history | 按版本倒序查看修改后的名称、状态、展示顺序、操作人和时间，可用 `before` 读取更早记录。 |
| 购物车 | GET /cart、POST/PUT/DELETE /cart/items/{sku} | user_id+sku_id，限制每 SKU 1–99 |
| 订单 | GET/POST /orders、GET /orders/{id}、POST /orders/{id}/{pay,cancel,receive} | 定位表和桶内均按当前 user_id；收件地址归属；服务器按 SKU 重算 |
| 商家商品和订单 | GET /merchant/{products,orders}、PATCH /merchant/products/{id}/visibility、POST /merchant/orders/{id}/ship | 请求角色 + 方法权限；数据库验证店铺 owner；跨店 ID 不返回结果 |
| 自营发货和物流 | POST /operations/orders/{id}/ship，GET /operations/orders/{id}/shipment | 运营和超管为已支付的自营订单录入物流公司和运单号。物流记录、发货状态和时间线同事务保存。顾客在自己的订单历史中查看运单。相同运单可重试，修改已录入的运单会返回 409。旧客户端仍可发送空请求发货。 |
| 按订单号查单 | GET /operations/orders/{id}，GET /support/orders/{id} | 运营和客服通过自己的角色入口查询单笔自营订单。订单号按字符串传递，查单结果与订单列表使用相同的数据字段。 |
| 顾客售后 | GET/POST /orders/{order}/after-sales，GET /orders/{order}/after-sales/{id}，POST /orders/{order}/after-sales/{id}/withdraw | 顾客为本人已支付订单填写问题类型及说明，读取处理记录或撤回待审核申请。提交用 `Idempotency-Key`。同一订单有待审核或已受理的申请时，继续查看原申请。 |
| 售后队列 | GET /operations/after-sales 与 /support/after-sales，GET 对应路径 /{id}，POST /operations/after-sales/{id}/{review,complete} | 按状态、订单号和游标查询自营申请。运营和超管可提交审核结果，并为审核通过的申请登记完成结果。客服可查进度。 |
| 聊天 | GET/POST /shop-chat/{shop}、GET /merchant/chat、POST /merchant/chat/{id} | 顾客本人、会话成员、商家当前有效店铺归属；商品卡需商品属于店铺 |
| 收藏/通知 | GET /favorites、PUT/DELETE /favorites/{id}、GET /notifications、PUT /notifications/{id}/read | 凭证绑定用户、通知 owner |
| 平台管理 | GET /admin/{users,shops,orders}、PATCH /admin/users/{id}/{status,staff-role} | SUPER_ADMIN 的入口与方法双校验；禁用/恢复写审计，不允许自我封禁 |

下单需 Idempotency-Key、X-Request-Nonce（16–80 位）、X-Request-Time（毫秒），同键同内容返回已有单，同键异内容返回 409。新订单仅可购买配置为自营店的商品；历史店铺订单保留。订单列表支持 before 游标。服务器用 8 桶固定路由及本地事务，商品和地址存快照；库存预留、沙箱结算和订单推进分别使用所属库的短事务。调度按条件认领重试，超时未付只进入可补偿的取消状态。用户与地址的账户域不可被其他域账号直接查询。

## 阶段验收状态

| 范围 | 当前 |
|---|---|
| v0.3 账号基础 | JWT、刷新/撤销、Redis 双维限流、注册、改密、个人资料、角色；独立 Spring Cloud Gateway、找回密码/短信、生产管理员引导待验收。 |
| v0.4 商品库存购物车 | 分类、搜索、SKU、店铺上下架、购物车、库存预留；商家新建商品、上下架之外的完整商品管理和 Redis 商品缓存待完成。 |
| v0.5 订单支付 | MySQL 八桶、库存预留/回补、防重复、沙箱收款、发货/收货；真实渠道、回调验签、退款/对账、独立 ShardingSphere/RocketMQ 待完成。 |
| v0.6 活动/消息 | 收藏、热词/联想、文本聊天、通知列表/已读、秒杀场次展示；秒杀成交、优惠券用券、STOMP 推送、附件与工单待完成。 |
| v0.7–v1.0 | Spring AI/RAG、完整可运维部署、全量负向测试、生产结算不能按已通过处理；见规划书和 ADR。 |

[自营增量功能与数据库](self-operated.md) · [后端分层](backend-structure.md) · [安全、边界和越权自检](runtime-checks.md) · [API/源码验证记录](RUNTIME-VERIFICATION.txt) · [运行版 ADR](adr/0003-local-runtime.md)
