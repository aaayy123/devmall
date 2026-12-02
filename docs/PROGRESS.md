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

## 004 · TX-01：订单工作流契约回归

- 生产注册保护已另开 [PR #3](https://github.com/aaayy123/devmall/pull/3)，不让云端排队阻断订单测试。SEC-02 生产所有权验证需确认邮件/短信发送渠道；期间保留开发验证与用户名生产回退。
- 订单本轮只补确定性 JVM 契约：相同幂等键再读原单，正文变化不写入，数据库截止时间拒付，已付款不可取消，订单所有权隔离与关闭回补单次。
- 不改交易逻辑或 SQL，现有 MySQL 并发和 SIG 定时恢复回归继续保留。单测用稳定时间戳和替身依赖，不替代 CI 真库并发。
- 验证：Maven 18/18；前端 lint、类型检查与构建通过；迁移历史无修改。独立 MySQL 上三组恢复断言通过；提交订单与支付/取消分别提交 1000 次请求，限流正常，只创建一张订单并且只进入一个终态。
- JaCoCo 对比仓库审计基线：整体行覆盖 5.38% → 11.76%（129/1097），分支 6.70% → 11.80%（74/627）；单测不是并发验收替代品。
- 三项自检：没有引入写接口、动态 SQL 或角色变化；六项测试分别覆盖幂等、时间、订单状态与归属；按订单 ID 查询、历史查询仍依赖映射层带主体的查询，非本人路径不读取历史。
