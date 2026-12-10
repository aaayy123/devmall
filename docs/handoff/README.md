# DevMall 项目交接

DevMall 是自营商城，前端为 Vue 3，后端为 Spring Boot 3，使用 MySQL 和 Redis。第一轮验收从运营发布商品开始，走完顾客下单、沙箱支付、运营发货、顾客确认收货。

| 入口 | 地址 |
|---|---|
| GitHub 项目 | [aaayy123/devmall](https://github.com/aaayy123/devmall) |
| 交接基线 | [codex/devmall-operations-catalog-page](https://github.com/aaayy123/devmall/tree/codex/devmall-operations-catalog-page) |
| 本机商城 | [http://127.0.0.1:5173/](http://127.0.0.1:5173/) |
| 本机运营工作台 | [http://127.0.0.1:5173/operations](http://127.0.0.1:5173/operations) |
| 本机后端健康检查 | [http://127.0.0.1:8080/api/v1/health](http://127.0.0.1:8080/api/v1/health) |

`127.0.0.1` 指访问者自己的电脑。接手人从 GitHub 拉取代码后，按运行指南在自己的电脑启动。需要让团队直接访问演示站时，按验收清单交付独立的测试站地址。 [本地运行指南](../runtime.md) · [网站验收清单](acceptance.md)

## 交接目录

| 文件 | 用途 |
|---|---|
| [README.md](README.md) | 项目、分支和网站入口 |
| [work-items.md](work-items.md) | 可直接派发的任务、优先级和验收条件 |
| [acceptance.md](acceptance.md) | 四个角色的验收路径和交付证据 |
| [review.md](review.md) | 本轮代码审查、真库验证和交付范围 |

## 当前代码状态

交接分支包含自营商品草稿、商品编辑、二级分类与品牌管理、草稿多规格、逐规格初始库存、发布、分页、在售补货及流水导出、库存盘点、按订单号查单、发货运单和沙箱订单主流程。接手人先按角色验收主流程，再从派工单领取后续功能。 [现有业务范围](../self-operated.md) · [派工单](work-items.md)
