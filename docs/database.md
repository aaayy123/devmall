# 阶段 2 · 数据库设计 / Flyway v0.2.0

> 本文记录阶段 2。后续本地运行版已经接入真实前后端并新增 order 域 V3；当前启动请看 [运行指南](runtime.md)。

## 目录

```text
server/devmall-{user,product,stock,cart,order,payment,promotion,search,message,ai}-service/
└── src/main/resources/db/
    ├── migration/V1__init_schema.sql
    └── seed/dev/V2__init_data.sql
deploy/
├── compose.yaml
└── db/{00-create.sql,domains.txt,runner/,demo-assets/}
scripts/{db_env.py,check_migrations.py,db_integration.py,db-ci.sh}
```

十个独立业务库，十份 V1、十份 V2。V1 仅建结构；V2 只在 DEV location，order/payment/AI 不造模拟交易结果。新增 V3 后 PROD 从 V1 跳到 V3 是预留 DEV 版本后的有意间隔。已发布 SQL 不改；第二次 Flyway 迁移跳过成功版本，历史校验失败不自动 repair。DDL 的 IF NOT EXISTS 不是 schema drift 修复。V2 用单个事务显式键插入，不覆盖业务字段，不刷新场次时间；DEV 与 PROD 不共用历史。

## 对象、关系与索引

| 业务库 | 主表、索引与访问入口 |
|---|---|
| user | user、user_address、user_address_preference、user_favorite、user_login_log、role、permission、user_role、role_permission、refresh_token/family、admin_audit_log、risk_denylist。用户名唯一，地址/收藏按属主，刷新令牌只存摘要。 |
| product | shop → product → product_sku/spec/image；category 自关联；brand、banner。按分类+可见状态+发布时间、新品状态+时间、店铺+更新时间查询。 |
| stock | stock、stock_log、stock_lock_record。按 SKU 主键，订单+SKU 唯一预留、事件+动作唯一日志。 |
| cart | cart_item。用户+SKU 唯一，按 user_id+删除状态+更新时间分页，勾选另有索引。 |
| order | order、order_item、order_status_log、order_address_snapshot 分 8 桶；order_locator、order_close_task 不分片。关单按状态+due_at，回收按状态+lease_until。 |
| payment | payment、payment_log、payment_settlement、refund。渠道事件去重、订单只承认一次收款、按状态+时间主动查单。 |
| promotion | coupon_template、user_coupon、coupon_operation_log、flash_sale_session、flash_sale_product、flash_sale_order。领券和回补唯一；活动按状态与开始/失效时间。 |
| search | hot_search、search_history、product_search_projection。热搜排序、历史按 owner、商品投影用 ngram 全文索引。 |
| message | notification、chat_conversation、chat_member、chat_message、chat_quick_reply。通知按接收人，消息按会话+时间，成员关系用于读写和订阅授权。 |
| ai | ai_chat_session、ai_chat_message、ai_knowledge_doc、ai_call_log、ai_daily_quota、ai_feedback。会话/消息按 owner；UTC 日用量复合主键。 |

每库都有 local_message、mq_consume_record；order/stock/payment/promotion 预留 Seata undo_log，默认不启用 AT，其他库无 AT 流程。跨库只传 ID / 事件，不做 JOIN/FK：user→shop，shop/category→product，sku→stock/cart/promotion，order→payment/stock/coupon，user/shop→聊天。订单按快照保留商品与地址，不依赖在售商品。生产首批 RBAC 管理员由阶段 3 受审计的独立引导，不与 DEV 种子混用。

InnoDB + utf8mb4，金额 BIGINT 分、数量 BIGINT；Java 用 long、Math.addExact/multiplyExact，不能先溢出再验证；订单行的库内乘法用 DECIMAL 中间结果。DATE/DATETIME(3) 为 UTC，秒杀用 starts_at <= now < ends_at。内部/外部 ID 由业务生成（Seata 内部流水例外）；订单 Snowflake；对外长 ID 字符串化，不作为权限。

## 订单分表与查询

- 同一订单的 4 张大表按订单 Snowflake `id mod 8` 绑定至物理桶 00..07；主表键 id，子表键 order_id。阶段 5 接 ShardingSphere，4 个 binding tables、同一规则，禁止无路由键的写请求。Snowflake 每毫秒的起始序列须散布到 8 桶，并校验 worker ID 与时钟回拨；当前阶段仅建表。
- 顾客明细先使用 order_locator 的 order_id + user_id，再到单桶以 id + user_id 查询；列表用 user_id、create_time、order_id 游标。商家列表用授权 shop_id，平台管理用 RBAC 后走状态/时间索引。订单与 locator 在同事务写入，按桶批读而非全片广播；关单任务可集中扫描。
- 估算（日单 2 万、平均 2.5 行）：每年 730 万单/1825 万行，每桶约 91 万单/228 万行；非测得容量。单桶热度或 P95 >100ms、复制延迟 >2s 时复评；迁移需复制、校对、双写与回切，不能直接改取模数。验证用 EXPLAIN ANALYZE 看复合索引、扫描/返回比例，慢 SQL 观察 performance_schema；热路径禁深 OFFSET 与前缀通配搜索，全量报表异步。

## 启动方式

已有本机 MySQL 不用手工建库：使用有建库和授权能力的管理员账号运行一次自动引导。若本机 JAVA_HOME 指向 Java 8，先切换到本机 JDK 17 或 21。
```powershell
# 已有 .env 则跳过生成；按本机实例端口调整。
python scripts/db_env.py --port 3306
Get-Content .env | Where-Object { $_ -match '^[A-Z0-9_]+=' } | ForEach-Object {
  $key, $value = $_ -split '=', 2
  [Environment]::SetEnvironmentVariable($key, $value, 'Process')
}
$env:MYSQL_ROOT_PASSWORD = Read-Host 'MySQL administrator password' -MaskInput
$env:DEVMALL_DB_ACTION = 'all'
mvn -B -q -f deploy/db/runner/pom.xml compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java
Remove-Item Env:MYSQL_ROOT_PASSWORD -ErrorAction SilentlyContinue
```

Compose 开发（默认本机 3307/6380）：`python scripts/db_env.py` → `docker compose --env-file .env -f deploy/compose.yaml up -d` → `docker compose --env-file .env -f deploy/compose.yaml logs migrate`。用 `docker compose --env-file .env -f deploy/compose.yaml ps -a` 看 migrate 退出码。已有卷不重跑挂载 SQL；migrate job 仍可幂等补齐，不修改已有账号密码；重跑用 `docker compose --env-file .env -f deploy/compose.yaml run --rm migrate`。单服务用环境变量 DEVMALL_DB_DOMAIN=user。已有 DEV 库的种子变更用新增版本或新的隔离库，别删除历史。

两层自建库：挂载 00-create.sql 和迁移 JDBC 的 createDatabaseIfNotExist=true，普通应用连接不带该标志。`all = bootstrap + migrate + grant`；`migrate/validate` 只读迁移账号环境，`grant` 只给业务表 DML，不授 Flyway/undo 表；两张用户审计表只允许 SELECT/INSERT。环境连接以 devmall_{域}_app / _migrator 命名，独立密码 DEVMALL_{域大写}_APP_PASSWORD / _MIGRATOR_PASSWORD。MySQL 默认 partial_revokes=OFF，对 DB grant 的下划线转义；若 DBA 改为 ON 应部署字面 grant，不能无验证复用引导。引导不撤销历史人工授权，生产须检查实际 grants。生产独立开启 TLS 校验证书、限制账号 host、注入密钥、不用 DEV Compose；新表在迁移之后由受限部署 job 授权。

后续 Spring 每服务直接复用资源：`spring.flyway.{url,user,password}` 单独配置，生产 `spring.flyway.locations=classpath:db/migration`，仅 DEV 加 `classpath:db/seed/dev`；应用另外连接 DML 账号。测试：`python scripts/check_migrations.py`；CI/Linux 用 `python -m pip install -r scripts/db-test-requirements.txt` 后 `bash scripts/db-ci.sh`。Windows 本次原生 MySQL 验证见 [VERIFICATION](VERIFICATION.txt)。

## DEV 数据

| 用户名 | 仅 DEV 的公开测试密码 | 角色 |
|---|---|---|
| dev-buyer | DevBuyer-2026! | 顾客 |
| dev-merchant | DevMerchant-2026! | 商家 |
| dev-admin | DevAdmin-2026! | 超级管理员 |

仅数据库预置，当前前端依旧用原来的模拟登录。含 9 分类、2 店铺、6 商品、7 SKU/库存、3 Banner、2 场次/4 个秒杀配置、券、热词、购物车、会话及通知。活动相对第一次安装，当前场 7 天内结束、下一场第 8 天开启；能展示不等于能抢，Redis 预热待阶段 6。种子自有 SVG 在 deploy/db/demo-assets/demo/，联调时把 demo-assets 作为 DEV 静态根供 /demo/*。不改当前前端 public；轮播先落到已有首页锚点。

来源：[Flyway locations](https://documentation.red-gate.com/flyway/reference/configuration/flyway-namespace/flyway-locations-setting)、[Flyway validate](https://documentation.red-gate.com/flyway/reference/commands/validate)、[Connector/J](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-connection.html)、[MySQL 镜像初始化](https://downloads.mysql.com/docs/mysql-linuxunix-excerpt-8.0-en.pdf#page=34)。
