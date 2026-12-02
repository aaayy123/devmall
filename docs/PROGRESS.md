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
