---
docCode: mcp-protocol-java-integration
title: MCP（Model Context Protocol）协议原理、安全边界与 Spring AI 接入指南
category: MCP_SPEC
---
# MCP（Model Context Protocol）协议原理与 Spring AI 接入指南

## MCP 协议架构与传输模式

Model Context Protocol（MCP）是由 Anthropic 发起并成为行业标准的模型外部上下文与工具连接协议，旨在解耦大模型宿主应用（MCP Host / Client）与外部数据源及工具服务（MCP Server）。MCP 定义了三类核心原语：`Tools`（模型可调用的结构化函数）、`Resources`（只读上下文资源）与 `Prompts`（可复用提示词模板）。

在传输层上，MCP 主要支持两种通信机制：
1. **Stdio（标准输入输出）**：适用于本地进程级工具调用（如桌面端 IDE 调用本地命令行工具），零网络端口暴露，但不适合容器化服务端多租户共享。
2. **Streamable HTTP / SSE**：适用于远程微服务或云端部署，Spring AI 提供 `spring-ai-starter-mcp-client` 与 `spring-ai-starter-mcp-server-webmvc`，可直接将 MCP Server 暴露的工具转换为标准的 Spring AI `ToolCallback` 注入 `ReactAgent`。

## 生产环境接入外部 MCP 工具的安全治理

在企业级 Java Agent 系统中，绝不能无条件信任外部 MCP Server 返回的工具描述与响应正文：
- **工具白名单与最小权限**：外部 MCP Server 动态返回的工具清单必须经过服务端白名单过滤，只向特定角色智能体暴露只读工具（如网页正文抓取、公开仓库元数据查询）。
- **SSRF（服务端请求伪造）防御**：针对网页抓取类工具（Fetch URL），必须在发起 HTTP 请求前解析目标域名 IP，严格拦截 `127.0.0.0/8`、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16` 及云厂商元数据地址 `169.254.169.254`。
- **超时与响应体积截断**：外部工具必须设置连接与读取超时（如 8 秒），并将提取后的网页正文截断在合理字符上限（如 4000~6000 字符），防止超大响应撑爆模型上下文窗口。
