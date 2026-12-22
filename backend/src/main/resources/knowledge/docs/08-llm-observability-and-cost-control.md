---
docCode: llm-observability-and-cost-control
title: 多智能体全链路可观测性、SSE 流式传输与 Token 成本熔断治理
category: LLM_ENGINEERING
---
# 多智能体全链路可观测性与 SSE 传输治理

## 节点级执行轨迹（Agent Trace）设计

在多智能体协作系统中，仅展示最终生成的报告会让用户面对长达十余秒的黑盒等待。工程上需要围绕一次 `research_session` 记录细粒度 `agent_trace_event`：
- 记录字段包括会话内递增序号 `seq_no`、节点名称 `node_name`（如 `planner`、`web_researcher`、`kb_researcher`、`critic`、`writer`）、事件类型 `event_type`（`NODE_START`、`TOOL_CALL`、`CRITIQUE_RETRY`、`NODE_END`）、结构化摘要载荷 `payload_json`、单步耗时 `duration_ms` 与消耗 `tokens`。
- 前端右侧透视舱订阅 SSE 事件流实时高亮当前激活节点，并在报告完成后支持从数据库完整回放整条推理证据链。

## Nginx 反代 SSE（Server-Sent Events）防缓冲配置

线上部署使用 Nginx 反向代理 Spring Boot 的 `SseEmitter` 或 Reactor `Flux` 流式接口时，若沿用默认代理缓冲配置，Nginx 会攒够一定字节数才向浏览器刷出数据，导致前端出现“卡顿十几秒后一次性蹦出整段文字”的假流式现象。

必须在 SSE 路由上显式关闭代理缓冲并延长读超时：
1. 后端响应头附带 `X-Accel-Buffering: no` 与 `Cache-Control: no-cache`；
2. Nginx 对应 `location` 块配置 `proxy_buffering off;`、`proxy_cache off;`、`chunked_transfer_encoding on;` 以及 `proxy_read_timeout 300s;`，并定期发送 SSE 心跳注释帧防止空闲连接被中间网关断开。

## 2C4G 轻量云服务器的内存与并发控制

在 2 核 4G 内存的云主机上同时运行 Spring Boot、PostgreSQL（含 `pgvector`）、Redis 与 Nginx，必须做严格资源预算：
- **JVM 内存边界**：容器启动参数固定 `-Xms384m -Xmx768m -XX:+UseG1GC`，避免堆内存无界膨胀触发宿主机 OOM Killer；
- **PostgreSQL 与 Redis 限额**：PostgreSQL 容器 `mem_limit: 512m`（`shared_buffers=128MB`），Redis 设置 `maxmemory 192mb` 与 `volatile-lru` 淘汰策略；
- **有界并行线程池**：多路研究员并行抓取外部网页与检索向量库时，使用固定大小有界线程池（如核心线程 4、最大线程 8）与全局并发调研信号量控制，杜绝慢外部接口拖垮整个 Web 容器。
