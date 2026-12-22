---
docCode: spring-ai-alibaba-stategraph
title: Spring AI Alibaba 图编排架构指南（StateGraph 与 LangGraph 对比）
category: AGENT_FRAMEWORK
---
# Spring AI Alibaba 图编排架构指南

## 核心编程模型：StateGraph 与 OverAllState

Spring AI Alibaba Graph Core 提供了面向 Java 17 与 Spring Boot 生态的原生有向有环图（Cyclic Graph）编排引擎。其核心对象包括 `StateGraph`（图拓扑定义）、`CompiledGraph`（编译后可执行图）以及 `OverAllState`（跨节点共享状态容器）。

与传统无环工作流引擎不同，`StateGraph` 原生支持在图中引入循环边（例如 Plan-and-Execute 架构中的 Critic 审校回跳补搜闭环）。开发者通过 `KeyStrategyFactory` 为每个状态键声明合并语义：
- `KeyStrategy.REPLACE`：后继节点返回的新值直接覆盖旧值，适用于研究大纲 `plan`、审校计数 `reflectionCount`、最终报告 `reportMarkdown` 等单值字段。
- `KeyStrategy.APPEND`：将多个并行分支或多轮循环产出的列表元素自动追加合并，适用于多智能体并行取证生成的证据池 `evidences`。
- `KeyStrategy.MERGE`：针对键值映射结构执行增量合并。

## 与 Python LangGraph 的核心架构差异

在企业技术选型中，Spring AI Alibaba 与 LangGraph 均采用“状态机 + 节点动作 + 条件边”范式，但在工程落地上存在显著差异：
1. **运行时与生态融合**：LangGraph 运行于 Python 生态，适合算法团队快速原型验证；Spring AI Alibaba 直接运行在 JVM 之上，天然复用 Spring Boot 依赖注入、事务管理、连接池（HikariCP）、MyBatis-Plus 与微服务治理体系，无需维护跨语言 RPC 桥接。
2. **智能体高层抽象**：Spring AI Alibaba 在底层 `StateGraph` 之上内置了 `ReactAgent`、`SequentialAgent`、`ParallelAgent` 与 `LlmRoutingAgent`，以及可插拔的 `ModelCallLimitHook`、`ToolCallLimitHook`、`SummarizationHook`，开箱具备防死循环与上下文治理能力。
3. **类型安全与序列化**：Java 端通过明确的 POJO 类型契约与 `SpringAiJacksonStateSerializer` 保障跨节点与跨进程持久化的结构稳定性，配合 `ReactAgent.callStructured` 可直接将大模型输出映射为强类型 Java 对象。

## 条件边与防死循环工程约束

通过 `addConditionalEdges(sourceNode, AsyncEdgeAction, routeMap)`，审校节点可以根据当前证据覆盖度动态决定路由至 `writer` 还是跳回 `research` 节点补充检索。在生产环境中，必须在图状态中维护显式的迭代计数器（如 `reflectionCount` 上限设为 1 或 2），同时在 `CompileConfig.builder().recursionLimit(15)` 中设置全局递归步数上限，双重防止异常模型输出引发无限循环消耗 Token。
