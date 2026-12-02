# 版本交付 · v0.1.0 / v0.2.0

未在远端创建 PR、标签、Issue 或 Release。阶段 0 的现有前端仍未连后端；不要把它误作 v1.0 成品。

## 分支和提交清单

| 版本 / 分支 | Conventional Commit / 文件 |
|---|---|
| v0.1.0 · feat/repo-foundation | `chore(repo): initialize devmall foundation` — 根 README/规范/工具、GitHub、规划/发布指南。若要纳入现有未跟踪前端，确认后单独 `chore(web): add existing storefront baseline`。 |
| v0.2.0 · feat/db-flyway | `feat(db): add staged Flyway migrations` — 十服务 SQL、种子素材、引导 JDBC/Compose、数据库文档和 ADR；`test(db): verify Flyway and database invariants` — 检查脚本和实测记录。此前没有已发布数据库设计要修；冲突决定见规划书和 ADR。 |

## 现有 origin：PR / tag 操作

以下适合 PowerShell，已安装并登录 GitHub CLI 后再运行。命令不覆盖现有 GitHub 项目。先审阅 `git status`，特别是未跟踪的 mall-web；不要使用 `git add .`。

```powershell
git fetch origin --prune
git switch -c feat/repo-foundation
git add -- .editorconfig .env.example .gitattributes .gitignore .github README.md CHANGELOG.md CONTRIBUTING.md SECURITY.md lefthook.yml scripts/check_commit.py docs/PLAN.md docs/repository-bootstrap.md docs/releases.md docs/pr-v0.1.0.md docs/pr-v0.2.0.md
git diff --cached --check
git commit -m 'chore(repo): initialize devmall foundation'
# 建议经审阅后在同一 PR 加前端基线，否则 v0.1.0 的 frontend CI 明确标记尚未接入。
# git add -- mall-web
# git commit -m 'chore(web): add existing storefront baseline'
git push -u origin feat/repo-foundation
gh pr create --base main --head feat/repo-foundation --title 'chore(repo): initialize devmall foundation' --body-file docs/pr-v0.1.0.md

# PR 被 Squash 合并后：
git fetch origin main --tags
git tag -a v0.1.0 origin/main -m 'DevMall v0.1.0'
git push origin refs/tags/v0.1.0

# 在 v0.1.0 合并后进入数据库分支；现有未跟踪数据库文件留在工作树。
git switch -c feat/db-flyway origin/main
git add -- server deploy docs/database.md docs/stage2-checks.md docs/adr docs/rollback scripts/db_env.py
git diff --cached --check
git commit -m 'feat(db): add staged Flyway migrations'
git add -- scripts/check_migrations.py scripts/db_integration.py scripts/db-test-requirements.txt scripts/db-ci.sh docs/VERIFICATION.txt
git diff --cached --check
git commit -m 'test(db): verify Flyway and database invariants'
git push -u origin feat/db-flyway
gh pr create --base main --head feat/db-flyway --title 'feat(db): add staged Flyway migrations' --body-file docs/pr-v0.2.0.md

# PR 被 Squash 合并后，且通过必要检查：
git fetch origin main --tags
git tag -a v0.2.0 origin/main -m 'DevMall v0.2.0'
git push origin refs/tags/v0.2.0
```

若团队同时在 main 合并其他变更，确认标的是该发布 PR 对应的 squash commit，不要机械使用最新 origin/main。Release 工作流在注解标签推送后读 CHANGELOG、上传源码快照，待各服务 Dockerfile 落地后构建 GHCR 镜像；RC tag 标记 prerelease、不覆盖 latest。

## 里程碑与建议 Issue

标签按 type:feature / type:bug / type:docs、service:<域>、priority:P0/P1/P2，另有 security、blocked。

| 里程碑 | Issue 标题 / 描述 / 验收 | 标签 |
|---|---|---|
| v0.1.0 | 启用仓库设置：保护 main、私人上报和分组 Dependabot；验收带 SHA 的 PR 必需检查可见，并确认实际 CODEOWNERS。 | type:docs, service:repo, priority:P0, security |
| v0.1.0 | 审核并纳入现有前端基线：确认无凭据、素材可分发、桌面三角色 mock 可启动。 | type:feature, service:web, priority:P0 |
| v0.2.0 | 每域独立迁移：DEV 10×V1/V2、PROD 10×V1，重复无新迁移，应用无 DDL/跨库。 | type:feature, service:db, priority:P0, security |
| v0.2.0 | 交易约束/兼容恢复：用例覆盖种子、索引、归属、并发合同；在隔离备份演练恢复。 | type:feature, service:order, priority:P0 |
| v0.3.0 | 接网关与账号：轮换、撤链、令牌与 RBAC 端到端通过。 | type:feature, service:user, priority:P0, security |
| v0.4.0 | 商品、库存和购物车 API：详情、精确金额/库存归属与同 SKU 交错提交。 | type:feature, service:product, priority:P0 |
| v0.5.0 | 交易/支付：订单快照、分片、验签和回调/关单竞态。 | type:feature, service:order, priority:P0, security |
| v0.6.0 | 优惠、搜索、消息：券回补、秒杀复原和会话订阅权限。 | type:feature, service:promotion, priority:P1 |
| v0.7.0 | AI：只读工具、会话归属、额度和注入/隐私回归。 | type:feature, service:ai, priority:P1, security |
| v0.8.0 | 管理、部署、压测：1000 并发、恢复演练及审计。 | type:feature, service:deploy, priority:P0 |
| v0.9.0 | 前后端联调与 RC：桌面角色、多入口和服务故障回退。 | type:feature, service:web, priority:P0 |
| v1.0.0 | 生产验收：闭环购物流程与安全/边界 checklist 全过。 | type:feature, service:release, priority:P0 |

变更条目见 CHANGELOG。v0.2.0 新增每服务 V1__init_schema.sql 与仅 DEV V2__init_data.sql，合计 20 文件。升级先备份/验证、先迁移后应用、更新权限；详见 [回滚](rollback/v0.2.0.md)。
