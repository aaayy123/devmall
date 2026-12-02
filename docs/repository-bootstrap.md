# v0.1.0 仓库初始化与基础设施

现有 `origin` 已配置；不要在这个 checkout 重跑首次初始化，也不要覆盖远程 main。采用 Monorepo：`mall-web/`、`server/`、`deploy/`、`docs/`、`scripts/`、`.github/`。根目录已有规范、钩子、README、SECURITY、CONTRIBUTING、变更记录。许可证建议 MIT；若仓库现有前端素材/模板归属未核清，不擅自授予许可证，核对依赖及素材许可并确认版权署名后再提交 LICENSE。

## 仅适用首次创建一个全新仓库

```powershell
git init -b main
git add -- .gitignore .gitattributes .editorconfig .env.example .github lefthook.yml scripts/check_commit.py README.md CONTRIBUTING.md SECURITY.md CHANGELOG.md docs/PLAN.md docs/repository-bootstrap.md
git diff --cached --check
git commit -m 'chore(repo): initialize devmall'
gh auth login
gh repo create devmall --private --source . --remote origin --push
```

已存在远程：`git remote -v`、`git fetch origin --prune`，按 [发布交付](releases.md) 开分支。要提交原工作区中未跟踪的前端，应先审阅 `git status --short --untracked-files=all -- mall-web`、排除密钥和无授权素材，再单独提交前端基线；不要与 DB 迁移混提交。

## 在 GitHub 手动开启

1. 只允许 Squash merge、默认 PR 标题作为提交、自动删已合并分支。保护 main：要求 PR、Code Owner 审查、必需检查、分支最新、会话解决、线性历史；禁 force push/删除，管理员不绕过。单人仓库无法自审：添加独立审查人后再启用强制审查。
2. PR 首次运行后选必需状态：frontend、backend、db-migration、commitlint、secrets、dependencies、codeql 两个语言矩阵和 image-scan。检查实际显示名；未运行/失败不要视作已通过。Tag v* 仅允许发布人创建，禁止覆盖/删除。GitHub 功能受仓库可见性与订阅限制；未提供这些保护时，记录缺口，不降低上线门禁。
3. 开启 Secret scanning、Push protection、Dependabot alerts/security updates、Code scanning、私人漏洞上报；CI action 固定 SHA，fork PR 不注入生产密钥，不使用 pull_request_target 执行分支代码。
4. 后端服务、业务并发套件和 coverage 尚不存在；后端工作流保留未来 Java 流水线并显式告知当前缺项，数据库有独立强制门禁。前端现状无 test script；工作流运行 lint/type-check/build，并在未来 test script 存在时执行。
5. GitHub 本地钩子：安装 Python、Lefthook、Gitleaks 后 `lefthook install`；服务端的 commitlint 同时检查 PR 标题和提交，依赖本地钩子并非唯一约束。密钥应急见 SECURITY。
