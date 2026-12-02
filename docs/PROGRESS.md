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

- GitHub [PR #2](https://github.com/aaayy123/devmall/pull/2) 的前端、两类后端与迁移检查全部通过，按顺序 squash 到基线分支（dcd7bf8），删除本轮远程分支。默认 main 暂不动。

## 003 · SEC-01：生产注册默认安全
- 没有短信与邮件所有权验证前，当前生产/未知环境公开注册仅开放用户名；DEV 保留邮箱/手机号界面。已有账号与登录路径保持不变。
- 由后端返回可选注册方式并强制执行同一规则；前端按回包展示，加载失败不猜测或发送注册请求。
- 保留多字段验证、IP 限流与注册默认 CUSTOMER。新增用户名不得与手机号格式冲突；已有用户名的 API 登录不变。
- 全新生产库联调发现健康检查错误依赖开发角色种子。保留角色表查询与 Redis Ping，但不要求已有角色行；模拟查询中断仍明确失败。
- 实测：17 项 Maven 测试通过；ESLint、vue-tsc、Vite 构建通过；MySQL 洁净 DEV/PROD 各十域迁移 27/15 项，重跑 0、校验通过。生产 Chrome：联系方式注册 403 且未写库、方式请求失败禁用表单、用户名成功注册顾客；开发 Chrome：邮箱/手机号注册、资料/改密、管理员角色分配仍可用。
- 自审：未知模式默认拒绝联系方式；只保护注册不阻断旧联系登录；空角色与数据库不可访问明确区分。无新依赖或变更历史迁移。真实验证码服务仍属于 SEC-02。

## 008 · TEST-01：会话撤销与刷新契约

- 安全自检：新增会话回归，不改认证代码、账户角色和刷新限流。验证旧刷新值第二次使用后整条会话链撤销、登出清理 Cookie、独立登录保持；原有改密/封禁测试不替代本批。
- 边界自检：AccountSessionContractsTest 五项覆盖过期与格式、固定会话有效期、重复撤销、数据库失败时拒绝及版本类型。HTTP 1000 次并发工作线程刷新结果为成功 1、401 46、限流 953；已签发的同链访问令牌随即统一失效。
- 越权自检：登出按 JWT 主体与会话家族双键；真实 MySQL 用哈希核对家族状态，未改其他账号或会话。
