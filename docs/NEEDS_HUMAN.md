# DevMall · 需要人工配合

| 优先级 | 事项 | 当前处理 |
|---|---|---|
| P0（生产） | 验证码发送、生产管理员初始配置、生产密钥托管 | 本轮仅本机隔离环境；不用真实短信/邮件/生产密钥，后续启用前需确认。 |
| P1 | Docker Compose 本机验收 | 当前机器无 Docker CLI，先使用同版本原生 MySQL 8.0 做洁净迁移；容器结果单独记录。 |
| P1 | GitHub CLI | 本机未安装 gh；Git 可绕过失效的本地代理直连 origin，优先沿用授权 Git 账户或 GitHub 官方 API，不全局改配置。 |
| P1 | Gitleaks/完整依赖审计 | 本机没有 Gitleaks；提交前进行本地候选扫描和检查，完整云端扫描以工作流真实结果为准。 |
| P2 | 支付渠道、物流与 AI 服务凭据 | 尚未接入；交易继续测试沙箱，任何密钥只由环境或密钥管理器注入。 |

## GitHub 交付状态

- P0 交付：当前账号向 `aaayy123/devmall` 推送时收到 HTTP 403 `You must verify your email address`。请在 [GitHub 邮箱设置](https://github.com/settings/emails) 完成验证。仓库设置、分支保护和 main 均未改动；待推送提交保存在本地功能分支。

- [基线 PR #1](https://github.com/aaayy123/devmall/pull/1) 与 [自营门禁 PR #2](https://github.com/aaayy123/devmall/pull/2) 已创建。机器未安装 gh，已使用授权 Git 凭据和 GitHub 官方 REST API；无需为已发出的 PR 登录或安装客户端。
- PR #1 的初次状态查询没有返回检查；PR #2 已回读前端成功、legacy/single 后端与迁移正在运行。这些结果不可互相替代。若基线 PR 仍不显示检查，请在 GitHub 查看 Actions 的运行状态和仓库策略；没有调整仓库、分支保护或 Actions 设置。
