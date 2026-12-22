---
docCode: hitl-and-postgres-checkpoint
title: Human-in-the-Loop 人工介入与 PostgresSaver 断点持久化实战
category: AGENT_FRAMEWORK
---
# Human-in-the-Loop 人工介入与 PostgresSaver 断点持久化实战

## 为什么多智能体需要 Checkpoint 断点持久化

在深度调研或企业高风险业务操作场景中，智能体不能在未经用户确认的情况下盲目执行耗时检索或外部写操作。由于 Web 服务遵循无状态 HTTP 请求模型，用户在浏览器端审阅研究大纲可能需要数秒到数十分钟，因此不能靠阻塞后端工作线程等待用户输入，而必须将 `StateGraph` 当前执行进度序列化落库。

Spring AI Alibaba 提供了实现 `ManagedCheckpointSaver` 接口的 `PostgresSaver`，利用业务系统现有的 PostgreSQL 数据源（通过 `CreateOption.CREATE_IF_NOT_EXISTS` 自动维护快照表）按 `threadId` 持久化每一步节点快照。

## 中断节点与反思回跳节点的解耦规范

在使用 `CompileConfig.builder().interruptBefore(...)` 配置人工确认挂起点时，有一个极易踩坑的架构细节：
- **错误做法**：直接配置 `interruptBefore("parallel_research")`。当首轮人工确认恢复执行后，若下游 `critic` 审校节点判定证据不足并通过条件边跳回 `parallel_research` 补搜，图引擎会再次命中 `interruptBefore` 导致任务在后台自动补搜阶段意外挂起。
- **标准做法**：在 `planner` 与 `parallel_research` 之间设立独立的轻量级 `plan_review` 节点，仅配置 `interruptBefore("plan_review")`。这样人工大纲确认只在进入检索前触发唯一一次，后续 `critic -> parallel_research` 的自反思循环可顺畅自动完结。

## 跨请求状态修改与断点恢复流程

当图执行停在 `plan_review` 前时，`compiledGraph.getState(runConfig).next()` 返回 `"plan_review"`。用户在前端增删或勾选子课题后，后端按以下三步无状态恢复执行：
1. 构造携带相同 `threadId` 的 `RunnableConfig`；
2. 调用 `compiledGraph.updateState(runConfig, Map.of("plan", approvedPlan), null)` 将用户修改后的 `ResearchPlan` 写入最新 Checkpoint；
3. 调用 `compiledGraph.stream(null, updatedConfig.withResume())` 或 `invoke(null, updatedConfig.withResume())` 从挂起处继续向下游节点推进。
