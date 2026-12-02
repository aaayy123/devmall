# DevMall 后端三层结构

参考本机 cloud3-nacos：**Controller → Service 接口 → ServiceImpl → MyBatis Mapper/XML → MySQL**。`ServiceImpl` 是 Service 层的实现，不是第四层。不拆现有运行包，不改 HTTP API 或已发布 Flyway 脚本。

```text
server/mall-service/
├─ src/main/java/dev/devmall/runtime/
│  ├─ controller/       # 路由、校验请求、从登录上下文取用户、授权入口
│  ├─ service/          # 业务接口及输入/输出契约（Controller 只依赖接口）
│  │  └─ impl/          # @Service 实现：业务规则、权限范围、事务和跨库流程
│  ├─ mapper/           # @Mapper 接口：方法签名、@Param、查询投影；没有 SQL
│  ├─ config/           # Spring Security、连接池、Mapper 装配及事务
│  ├─ dto/              # 请求契约
│  └─ common/           # 异常、ID、加密
├─ src/main/resources/
│  ├─ application.yml
│  └─ mapper/           # XML：SQL、动态条件和 resultMap
└─ src/test/java/dev/devmall/runtime/
```

| 场景 | Java 调用 | SQL 位置 |
|---|---|---|
| 账号、登录和令牌轮换 | AccountController → AccountService → AccountMapper | AccountMapper.xml |
| 收货地址 | AccountController → AddressService → AddressMapper | AddressMapper.xml |
| 首页、商品与搜索 | CatalogController → CatalogService → ProductMapper / SearchMapper / PromotionMapper | ProductMapper.xml / SearchMapper.xml / PromotionMapper.xml |
| 购物车 | OrderController → CartService → CartMapper / StockMapper | CartMapper.xml / StockMapper.xml |
| 订单下单、分页与恢复 | OrderController → OrderService → OrderReadMapper / OrderWriteMapper | OrderReadMapper.xml / OrderWriteMapper.xml |
| 库存和模拟支付 | OrderService → StockService / SandboxPaymentService → StockMapper / PaymentMapper | StockMapper.xml / PaymentMapper.xml |
| 结账后清理购物车 | OrderService → CartCleanupService → CartCleanupMapper | CartCleanupMapper.xml（连订单库） |
| 聊天、通知、收藏 | MessageController → MessageService → MessageMapper / FavoriteMapper | MessageMapper.xml / FavoriteMapper.xml |

**怎么找 SQL：** Java 接口 `AddressMapper.find(userId, addressId)` 对应 `AddressMapper.xml`，其中 `namespace` 是接口全名，`<select id="find">` 的 ID 与方法名相同。值走 `#{...}` 绑定；集合走 `<foreach>`；订单物理表见 `OrderShardTables.xml`，只在 8 个固定分桶中选择，不从请求拼表名。Controller 不直接调用 Mapper 或 ServiceImpl。例如 `AccountController.defaultAddress` 调用 `AddressService.makeDefault`，Spring 注入 `AddressServiceImpl`，实现再调用 `AddressMapper.find` 和 `AddressMapper.storeDefault`。Service 决定用户和店铺范围，XML 同时写入资源 ID 与归属条件。

**事务：** `PersistenceConfig` 将每个 Mapper 显式绑定业务库，使用 MyBatis-Plus 及 MyBatis-Spring 的 `SqlSessionTemplate`，与 Spring 事务共用连接池；不增加 DAO、`JdbcTemplate` 或 JDBC 行映射。订单草稿和购物车清理任务同一个订单库事务；库存、支付、购物车分别走原来的本地事务和重试/补偿，不引入跨库事务。版本脚本继续留在原来的各域 `db/migration/` 目录。

`ArchitectureTest` 验证 12 个服务／策略均有接口和 Spring 实现，Controller 不直接依赖实现类，并防止 SQL 回流到 Java；`MapperXmlTest` 核对 XML 与 Java 方法绑定、归属条件、分桶和排序白名单。
