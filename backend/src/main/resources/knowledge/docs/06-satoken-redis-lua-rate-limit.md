---
docCode: satoken-redis-lua-rate-limit
title: AI 应用网关鉴权与防刷：Sa-Token 会话管理及 Redis Lua 原子配额设计
category: AI_SECURITY
---
# AI 应用网关鉴权与 Redis Lua 原子配额设计

## Sa-Token 在 Spring Boot 4 与 Redis 环境下的落地方案

在面向面试官与外部体验者的在线 AI 产品中，采用 Sa-Token 配合 Redis 存储会话兼具轻量与高可控性：
- **无感支持 SSE 流式请求**：配置 `is-read-cookie: true` 并开启 `http-only: true`、`same-site: Lax`，浏览器原生 `EventSource` 建立 SSE 流连接时会自动携带 `ds_token` Cookie，无需在 URL 查询参数中暴露敏感 Token。
- **Spring Boot 4 Jackson 3 序列化适配**：引入 `sa-token-jackson3` 插件后，其内置的 `SaJsonTemplateForJackson3` 默认启用多态反序列化白名单校验。任何存入 `SaSession` 的自定义视图对象（如 `UserVO`）必须实现 `SaJsonType` 接口，并在 `META-INF/satoken/sa-json-type.list` 文件中声明完整类名。
- **密码重置即时踢下线**：管理员重置公共演示账号密码或禁用到期账号时，调用 `StpUtil.logout(userId)` 即可清理 Redis 中该账号关联的全部活跃 Token，旧会话毫秒级失效。

## 为什么采用“发起预留上限 + 执行实时记账”的两级配额

单次多智能体深度调研通常包含规划、多路检索、审校与撰稿共 10~20 次大模型调用。如果只在每次调用时检查计数，任务跑到第 15 次时若配额耗尽会直接中断报错，既浪费了前 14 次的 Token 费用，又给用户留下残缺结果。

因此标准方案是通过 `reserve_quota.lua` 脚本在任务发起瞬间原子校验五个维度：
1. 全站当日累计 Token 未超过熔断阈值 `global-daily-token-limit`；
2. 当前账号当日已用会话数 + 1 不超过账号上限；
3. 当前客户端 IP（IPv6 按 `/64` 网段前缀归并）当日已用会话数 + 1 不超过 IP 上限（防止公共体验号被单一访客刷空）；
4. 账号与 IP 当日已消耗模型调用次数加上单次预留上限 `session-model-call-cap` 均未超限。

只有五项校验全部通过，Lua 脚本才原子递增会话计数；在图执行过程中再按真实发生的大模型调用次数与 Token 数记账。
