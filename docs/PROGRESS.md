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

## 006 · CI-02：依赖与迁移门禁修复（首批）

- GitHub 基线上，密钥扫描通过；前端依赖门禁发现 cross-spawn 7.0.6（GHSA-ghv9-86vm-4v8m），迁移门禁另有 Maven 短插件名前缀解析失败。只刷新同依赖范围到 cross-spawn 7.1.2，并在迁移入口明确写出 POM 已固定的 exec 插件坐标。
- 自检：不放宽审计阈值，不改变运行角色、接口、SQL 迁移或数据库账号；不触碰现有数据库卷。前端官方 registry 复扫无已知漏洞；冻结安装、lint、类型检查和 build 通过。两个 Maven 调用在隔离 DEV/PROD 各验证 10 域，Windows 和 shell 启动脚本语法通过。
- 仍阻止基线合并：MySQL 8.0.45 镜像扫描报告高危项。下一批验证独立 8.4 LTS 候选，不把候选测试当成生产升级。

## 007 · CI-02：MySQL 8.4 候选环境

- 独立候选流水线按官方多平台摘要启动临时 MySQL，分开报告 DEV/PROD Flyway 测试与镜像安全门禁。默认 8.0.45、历史基线和 Compose 生产路径保持不变；未启动任何已有数据卷。
- 自检：已验证候选摘要、已知选择与未知配置拒绝、actionlint、脚本语法和历史迁移不变；不涉及 API 与用户资源权限。候选的镜像与真库结论取 GitHub 任务状态，未经结果不宣布替换生产镜像。

### 007 追加：候选测试版本断言

- 首轮 MySQL 8.4 已启动并校验 DEV 迁移，但测试脚本仍把 8.0 写死；现按候选/正常门禁明确验证各自预期系列，未知或不匹配版本拒绝。安全扫描高危项仍未清零，部署默认值不变。
