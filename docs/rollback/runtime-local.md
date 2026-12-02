# 本地运行版升级和回退

- 先备份并在隔离库跑 Flyway，再起 API 与前端。新增仅 order 域的 V3__order_workflow.sql；已有 20 份 V1/V2 不动。生产仍不扫 DEV 种子目录。
- 回退应用时停新版本进程，恢复原前端及已发布运行包；不要删除 order_flow，也不要修改 history。以前的阶段 2 没有真实交易前端；回退到它会恢复 mock UI，不等于把新订单迁回 mock。保留数据、地址密钥、审计与幂等记录。
- 部分交易正在库存预留/沙箱结算时，不从应用外擅自更改状态；先暂停入口，备份并核对 order_locator/order_flow、stock_lock_record、payment_settlement，再按人工恢复方案处理。测试用源码反向补丁只用于独立副本，不接触 MySQL。
