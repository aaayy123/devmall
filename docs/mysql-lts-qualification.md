# MySQL 8.4 LTS 候选验收

当前 Compose 与正常 CI 继续使用 MySQL 8.0.45，基线镜像门禁不放宽。官方 `mysql:8.4.13.1` 仅用于新建的 GitHub Actions 临时容器，绑定多平台清单摘要；不挂载已有 MySQL 卷，不升级本机 MySQL 或已有库。

| 验收 | 通过条件 |
|---|---|
| 候选镜像安全 | 固定镜像上检测的 HIGH/CRITICAL 为零，不加忽略规则 |
| Flyway | DEV/PROD 干净库初始化，共十域；二次执行零变动；校验历史及生产不灌 DEV 种子 |
| 业务兼容与现有数据（后续） | 用备份的隔离副本先过 MySQL Shell Upgrade Checker，再验证购物主流程、幂等和回补；实际进行备份恢复演练 |

前两项在候选工作流中独立显示，任一失败均如实保留。候选通过后才评估改变部署默认值。8.0 与 8.4 之间不通过拿旧镜像重新挂载升级后的卷来回退；生产回退须使用升级前经演练的备份和旧版本部署资源。

## 第一轮云端结果

- [候选镜像扫描](https://github.com/aaayy123/devmall/actions/runs/46940085879/job/143671974926) 未通过。操作系统报告 9 项高危，镜像内另有工具组件的高危/严重报告；原镜像和候选均不满足当前门禁。
- [候选迁移日志](https://github.com/aaayy123/devmall/actions/runs/46940085879/job/143671974231) 显示 MySQL 8.4 DEV 十域已执行二次迁移和校验，但数据库测试的旧断言只接受 8.0，后续用例未跑完。现在候选明确校验 8.4、常规持续校验 8.0；仍需实跑完整候选门禁。Flyway 11.8.2 还报告未经测试的版本警告，不能将此结果当作正式支持证明。

- [Docker Official Image 标签](https://hub.docker.com/_/mysql/tags?name=8.4.13.1)
- [MySQL 8.4 升级路径](https://dev.mysql.com/doc/refman/8.4/en/upgrade-paths.html)
- [MySQL 8.4 升级准备检查](https://dev.mysql.com/doc/refman/8.4/en/upgrade-prerequisites.html)
