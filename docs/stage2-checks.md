# 阶段 2 自检

## 安全

| 用户条目 | 阶段 2 证据 / 后续验收 |
|---|---|
| Access 15–30 分钟 / Refresh 7 天、单次、轮换/复用撤销 | 有 refresh_token 的 parent/token 唯一、family 状态与 expiry；阶段 3 在事务中消费/轮换，验证重用撤链、并行刷新，20 分钟 Access。 |
| 登出、改密、封禁即时失效 | 有用户 token_version 和 family。阶段 3 实现每次可信版本校验、缓存失效与 Redis 不可用策略。 |
| JWT 密钥/alg/exp/iss/aud | 无 JWT 接口；阶段 3 用 ≥256 位密钥、显式白名单验证、密钥轮换和负向用例。 |
| 注册/登录/验证码/找回限流、锁定、防枚举；密码策略 | DEV BCrypt cost 12；风险拒绝表和登录审计；阶段 3 实现双维度限流、退避、通用响应以及 Unicode/BCrypt 72 字节校验。 |
| 资源归属 / 网关 RBAC+服务注解+审计 / 内部认证 / ID 枚举 | 本阶段已测购物车/聊天作用域、审计只增和 DB 分权；DB 非逐行 API 权限。后续按下表落实所有用户/商家/平台/内网授权。 |
| DTO/VO、Validation、防 mass assignment、动态 SQL 白名单 | JDBC 引导密码参数绑定，动态标识符严格校验；实测 SQL 绑定保留特殊字符。Spring DTO/排序/参数边界随各服务验收。 |
| XSS、上传、SSRF、站内 redirect、错误与日志 | Banner 只允许站内开头基础约束，后续进行完整 URI 解码/协议与反斜线检查；第 3/6/7 阶段落实重定向白名单、输出净化、对象存储与魔数限制、URL allowlist/出站隔离、结构化单行日志/脱敏错误。 |
| 手机/证件/地址/邮箱、密钥管理 | 数据库用 VARBINARY AEAD 密文列（收件人与地址快照同），查找列用 HMAC，版本字段支撑轮转；没有自造 PII。阶段 3/5 实现 AES-GCM + 每值随机 nonce + AAD；加密与 HMAC 独立 KMS 键。响应仅遮罩字段；商家履约访问限定目的、审计、短时授权。 |
| CSP/CORS/安全头、依赖扫描 | GitHub 有依赖扫描入口，未运行 GitHub 安全扫描。HTTP 头/CORS 随阶段 3 网关，实现 HTTPS 后启用 HSTS。 |
| 服务端重价、防刷、nonce/时间戳、关键接口幂等 | 库内金额 CHECK、幂等键和 nonce 唯一；业务签发/重算/频控/黑名单待阶段 4–6。锁表对同键不同请求摘要必须报冲突。 |
| 支付验签/IP/金额/订单、重复与晚回调 | 支付回调唯一、收款唯一、零元内结限制已测；阶段 5 验签、来源 IP（可信代理）、逐项校验、渠道查单及晚款补偿。 |
| AI 只读、归属、确认写入、注入/隐私/配额 | AI 会话属主列、密文和日额度 CHECK；第 7 阶段建立有限工具清单（只读）、可信上下文、确认令牌、内容脱敏/过滤/输出上限，不将系统提示、工具凭证发给用户或日志。 |

## 边界自检与测试名

| 已在阶段 2 验证 | 用例 |
|---|---|
| 版本连续、无跨库外键、DEV/PROD 历史隔离，DB 分权、审计不可删 | test_migration_layout、test_schema_structure、test_immutable_migrations、test_history_and_accounts |
| 种子存在/生产无种子、特殊字符参数绑定、购物车 0/负数/超过上限、非属主写入拒绝、聊天成员隔离 | test_seed_and_scoped_sql |
| 8×4 表、路由桶错误、商品行金额防溢出、秒杀反向时间/差 1ms、外部支付金额 0 拒绝/内部允许、支付重复接受拒绝 | test_constraints_and_shards |
| 最后一件 / 单次库存回补 | test_1000_stock_last_unit_and_single_release |
| 提交重复 / 支付与关单竞争 | test_1000_only_one_order_claim_and_close_or_pay |
| 单券限额、单次锁券/返还 | test_1000_coupon_single_claim_lock_release |

并发每竞态一次放行 1,000 个任务，24 个同时工作的连接；验证的是库内原子操作契约，不是 1000 条同时 active MySQL 连接或 1000 HTTP 请求压测。不覆盖购物车同 SKU 真接口、秒杀预热和 Redis 重启、订单/支付跨服务回调、限流、实际 STOMP、异常下游、注销等业务路径。参数矩阵（空白、null、Unicode、深分页、集合/请求体、时区、DST/闰年、临界时间）、小数/溢出、重放、全链路≥1000并发分别随服务上线验收。

阶段 3–8 故障基线：Redis 不可用时高风险写操作失败封闭，热点读可限流回源；MQ 不可用时事务提交后 outbox 留档，状态只显示已受理（不可显示已操作），6 次指数退避后进死信并告警；一致性读走主库或版本栅栏。MySQL 行锁建议 3s、短事务 5s；未知是否提交先查幂等结果。网络调用在事务外；第三方支付超时主动查单；普通服务读超时/模型超时显式报失败或降级，不制造成功状态。多节点定时任务使用条件认领/租约、栅栏令牌与唯一事件，副作用幂等；必须在服务阶段实际配置并测试。注销和密钥轮换均涉及保留策略，法定保留窗口要在上线前确定。

## 越权自检（本阶段新增 HTTP 接口：0）

以下是后续 API/SQL 合同，认证上下文取主体，前端无权指定 user_id。后台详情不是直接复用开放买家接口；默认最小作用域。资源不存在和不属于本人返回一致的 404 口径。

| 按 ID 场景 | 归属校验位置 |
|---|---|
| 地址、默认地址、收藏、搜索历史 | 用户/搜索服务 Mapper 的 user_id + id + is_deleted；默认地址行与地址属主同事务核验。 |
| 购物车增改删/明细 | Cart Mapper 所有 ID 路径用 user_id + id，并在加购时根据 SKU 服务端拿商品/店铺。 |
| 订单、订单行、快照、支付/退款 | Order locator 及物理桶都带 user_id；支付/退款 Mapper 带 user_id，商家从授权 shop locator 及履约权限校验。 |
| 用户券、秒杀参与 | Promotion Mapper user_id + 资源 ID；商家只能操作授权店铺的活动模板。 |
| 通知、聊天消息和上传引用 | Notification 用 recipient user_id；消息读/写、STOMP 订阅验 chat_member（还需活跃店铺/客服授权）；订单卡片调用订单域再次核验。 |
| AI 会话、消息、反馈 | AI Mapper user_id + session/id；工具强制认证上下文，不接受模型 user_id。 |
| 商家商品、平台管理、内部任务 | 商品服务校验 shop.owner_user_id 并关联商品 shop_id；平台网关与服务权限双检查、写审计；内部签名入口与网关路由隔离。 |

当前执行证据见 [VERIFICATION](VERIFICATION.txt)。
