# DevMall · 迭代进度

- 起始 UTC：2026-12-02T17:18:12Z。
- 已保存工作区：`git stash push --include-untracked` → `d3ca8a6`，再 `git stash apply --index` 恢复；快照保留。项目私密的 `.env`、`.local`、node_modules 不在工作区提交范围。
- 远程基准：直接连接成功，`origin/main=d7ddcd3`；分支设置未改。

## 000 · 第零步：盘点

- 输出 [现状盘点](AUDIT.md)、[待办队列](BACKLOG.md)、[需要人工事项](NEEDS_HUMAN.md)。
- JDK 21 Maven verify、前端 lint/build、actionlint、运行健康均通过；在原生 MySQL 的隔离前缀检查迁移。Docker、完整 Actions、依赖扫描结果不计通过。
- 下一轮 BASE-01：远程只有 README；先审核现有文件并建立可构建基线，不将历史工作区误记为本轮实现。


- DEV 干净前缀首次 Flyway 27 项；PROD 干净前缀 15 项；各 10 域，重复执行 0，checksum 全部通过。使用本地专用 MySQL；测试脚本仅在隔离副本中替换固定测试前缀守卫，断言不变，DEV/PROD 各 6 组通过（库存最后一件/单次回补、订单支付/关单、券单次领用三组各提交 1000 个任务）。
- 浏览器本地站点与 API 健康已确认；前一个账号批次的真实浏览器联调不计入今天的 JVM 覆盖率。

## 001 · BASE-01：登记现行可构建基线

- 已确认远程 main 是唯一初始 README 提交。先在独立分支纳入现有 Vue、Java、Flyway、规范和 CI，而不是重新实现已有模块。
- 三项自审：不提交本机运行数据或凭据；不把 SQL 目录当成独立微服务；不将本地测试通过冒充 GitHub Actions 或生产验收。
- 基线 `084f0ab` 已推送为 `chore/devmall-audited-baseline`；[PR #1](https://github.com/aaayy123/devmall/pull/1)。GitHub API 回读为打开，暂未列出 workflow 或 check run；没有据此合并或打标签。

## 002 · CI-01：自营集成门禁

- 保留原 legacy 商家集成路径，另设 single job；每个 job 使用自己的 GitHub Actions 服务实例。自营路径依次运行联系方式和角色、购物主链及关单补偿脚本。
- 自营测试继承原有限流，不调生产默认参数；9 次注册请求保持在 10 次测试窗口配额内。启动未就绪应使 CI 明确失败并保留最近日志。
- 基线 PR 未合并时以它为依赖分支，不把没有运行记录当作通过。
- 本地验证：Maven verify、前端 lint/type-check/build、actionlint、两个 shell 语法检查和 Flyway 不变检查均返回 0。手动启动隔离的 refdev，本地运行 bash scripts/self-operated-smoke.sh，三组脚本均通过：身份/角色、主交易/分页、库存/订单补偿。非 CI 启动器和未授权写入的 fixture 启动器都返回预期的 2。
- 自审：legacy/single 保持各自的前缀、端口和 GitHub 服务容器；健康检查超时明确失败；不传迁移用户凭据给应用，不改任何发布迁移。
- GitHub API 在基线合并前返回 0 个 workflow run、0 个 check；本地通过不替代 GitHub 门禁。生产注册与验证码仍是下一批优先项。

## 005 · API-01：自营商品草稿（第 1 批）

- 运营工作台的 Element Plus 表单创建商品和首个规格；默认草稿，SKU 禁售，既不进入公共目录也不初始化库存。库存、发布和商品编辑分批交付。
- 安全自检：JWT 主体与服务端自营店配置决定归属；请求层与方法层均限制到运营/超管；参数化 MyBatis XML、DTO 字段白名单、IP/账号限流、时间窗口及 nonce。商品、SKU、审计命令单事务提交；消息、支付、AI 不在此批。
- 边界自检：CatalogDraftServiceTest 含五项；verify_catalog_drafts.py 检查数值、Unicode、二级分类、请求元数据、重复冲突与未授权写；browser_catalog_drafts.cjs 验证丢失成功响应后重试返回同一单据。
- 越权自检：草稿提交只接收分类 ID，SQL 验证已启用的两级分类和自营店；未登录/顾客/客服不提交，不能指定主体或店铺。公开详情、购物车和既有上下架入口均不接受草稿。
- 局部验证：Maven 17/17，Vue lint/类型/构建通过；MySQL 8 洁净 DEV 28、PROD 16 项迁移，二次均 0 且校验通过。隔离 API 1000 次并发工作线程提交（29 成功、971 限流）仅写一份商品、SKU 和审计记录；Chrome 回归通过。

### 005 追加：运营列表回归

- PR #5 云端完整自营测试先插入 105 条高 ID 已上架记录，再保存草稿；旧列表按 ID 排序并截断到 100，导致草稿虽落库但运营不可见。
- 运营列表改为草稿优先，再按创建时间和 ID 倒序；商城、商家列表及权限不变。现有 API 保留最多 100 条的契约，筛选与分页在后续单独交付。
- 重跑同序的真实 MySQL 自营整套脚本、Maven 17 项均通过；其中断言新草稿出现在运营列表首位。按原归属与限流拒绝越权，未改迁移或既有订单/库存数据。

### 005 追加：迁移门禁与草稿审计权限

- 云端 Flyway 已加载商品域 V5；校验脚本的硬编码历史仍只识别 V1–V4。现在期望按相应环境的迁移目录生成，逐项校验顺序与成功状态；生产仍严格排除 DEV 种子。
- 草稿审计命令对商品应用账号为 SELECT/INSERT，旧测试环境重复授权后也禁止 UPDATE/DELETE。商品/SKU 正常写入；本轮仅隔离库操作。
- 隔离 MySQL 8.0 洁净 DEV/PROD 分别执行 28/16 项、重复 0；每个环境的六组真实约束、权限和并发断言通过。未改 V5 或先前的发布迁移。
