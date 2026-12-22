# DeepSight（深见）— 多智能体深度调研与私域知识工作台

> **基于 Spring AI Alibaba `StateGraph` + `ReactAgent` + PostgreSQL `pgvector`/`pg_trgm` 双路 RRF 混合检索的生产级多智能体工程实践系统**

DeepSight（深见）面向复杂技术选型与架构调研场景，将 **Plan-and-Execute 任务拆解**、**Human-in-the-Loop（HITL）人工大纲审批断点恢复**、**私域知识库与公网搜索并行自主取证**、**Critic 质量评估与条件回跳补搜** 以及 **编号证据池零幻觉流式撰稿** 融为一体，并配备完整的 **RAG 检索对照评测实验室** 与 **防刷双层原子配额护栏**。

---

## 1. 核心架构亮点

### 1.1 有状态多智能体图编排（`StateGraph` + `PostgresSaver`）
```text
START ──▶ [planner] ──(interruptBefore)──▶ [plan_review (HITL)]
                                                  │ (用户确认/增删改大纲后基于 threadId 断点恢复)
                                                  ▼
          ┌────────────────────────── [parallel_research] ──────────────────────────┐
          │ 并发分支 A：kb_researcher (ReactAgent + 双路 RRF 私域混合检索工具)         │
          │ 并发分支 B：web_researcher (ReactAgent + 级联联网搜索 + 防 SSRF 正文提取)   │
          └───────────────────────────────────────┬─────────────────────────────────┘
                                                  ▼
                                              [critic]
                                     ┌────────────┴────────────┐
                     覆盖度不足且 reflectionCount < 1         达标或已达补搜上限
                                     ▼                         ▼
                        生成 targetedFollowUpQueries        [writer] (DashScope 流式逐字撰稿)
                        自动回跳至 parallel_research            │
                                                               ▼
                                                              END
```
- **状态持久化与优雅重连**：基于 `PostgresSaver` 持久化图快照，配合 `SessionEventHub`（`agent_trace_event` 落库 + `SseEmitter` 历史快照补发），页面刷新或网络闪断后可无损恢复执行轨迹与流式正文。
- **消除引用幻觉的硬隔离机制**：检索切片与外部网页由 `CitationPoolService` 统一去重并分配会话内递增编号 `[1]..[N]`，同时以 `<reference_data>` 标签包裹防范间接提示词注入；`Writer` 严禁自行拼装 URL，前端点击 `[n]` 角标即可一键联动高亮右侧溯源卡片。

### 1.2 双路 RRF 混合检索与量化评测实验室（Hybrid RAG）
- **结构化切分**：`MarkdownSectionChunker` 解析 YAML 元数据并按 `# / ## / ###` 标题层级切分，在每个切片头部自动注入 `【文档标题 > 二级章节 > 三级小节】` 语义面包屑，消除跨章节指代丢失。
- **增量同步**：对文档正文计算 `SHA-256` 哈希，内容未变时启动检查耗时 `< 50ms`，零冗余 Embedding 调用。
- **双路召回 + RRF（`k = 60`）融合**：
  - **语义向量路**：DashScope `text-embedding-v3`（1024 维）+ PostgreSQL `pgvector` HNSW 索引。
  - **精确关键词路**：PostgreSQL `pg_trgm` GIN 三元组索引 + 专有类名/配置项标识符提取加权。
- **20 题基准评测实测数据**（10 道自然语义问句 + 10 道精确标识符/配置项问句）：
  - **Top-4 纯向量检索**：`HitRate@4 = 90.0%`，`MRR = 0.875`
  - **Top-4 双路 RRF 混合检索**：`HitRate@4 = 95.0%`（**+5.0%**），`MRR = 0.925`（**+0.050**，其中标识符类查询 `HitRate@4` 达 **100%**）

### 1.3 云公网演示安全与成本治理护栏
- **闭环登录态与面试官体验账号**：基于 `Sa-Token + Redis + BCrypt` 实现管理员后台一键派发面试官专属体验账号、登录失败防爆破锁定及审计日志；预置 2 篇零成本精选调研回放。
- **Redis Lua 5 维原子配额防刷**：在单次 Lua 脚本中原子校验并预留 **全站日 Token 熔断池 + 账号日会话/调用上限 + 可信客户端 IP（IPv6 `/64` 归并）日上限**；通过原生 `ModelInterceptor` 精准计量每次 `ReactAgent` 工具循环的真实 Token 消耗。
- **全链路 SSRF 防护**：`SafeUrlGuard` 在发起网页抓取前解析域名全部 IP，拦截回环地址、内网网段与云厂商元数据地址（`169.254.169.254` / `100.100.100.200`）。

---

## 2. 技术栈一览

| 层级 | 技术选型 |
| :--- | :--- |
| **后端框架** | JDK 17、Spring Boot `4.2.1`（Jackson 3）、MyBatis-Plus `3.5.19`、Flyway |
| **AI 与智能体** | Spring AI `2.1.1`、Spring AI Alibaba `2.1.0.1`（`StateGraph`、`ReactAgent`、`ModelInterceptor`、`DashScope`） |
| **数据与向量库** | PostgreSQL 16（`pgvector` HNSW 向量索引 + `pg_trgm` GIN 索引）、Redis `7.4` |
| **安全鉴权** | Sa-Token `1.46.0`（HttpOnly Cookie + Redis 会话同步 + Jackson 3 类型白名单）、BCrypt |
| **前端工作台** | React 19、TypeScript 5.8、Vite 6、Tailwind CSS v4（Liquid Glass 光学导航层 + 高对比度阅读纸张层） |
| **容器化交付** | Docker Compose（2C4G 内存预算精算）、Nginx（SSE 零缓冲流式反代） |

---

## 3. 快速启动指南

### 方式一：本地前后端开发联调

1. 在工作区准备 `.env` 配置文件（参考 `.env.example` 填入 PostgreSQL、Redis、DashScope API Key 与初始管理员密码）。
2. 启动后端服务：
   ```bash
   cd backend
   mvn spring-boot:run
   ```
3. 启动前端开发服务器（默认监听 `5173` 并代理 `/api` 至 `8080`）：
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
4. 浏览器访问 `http://localhost:5173`，使用 `.env` 中配置的管理员账号登录（或在管理后台创建面试官体验账号）。

### 方式二：2C4G 云服务器 Docker Compose 一键部署

项目已针对 **2 核 4GB** 云主机完成容器内存限额调优（PostgreSQL `1024MB` + Redis `256MB` + 后端 JVM `-Xmx768m` / 容器 `1152MB` + Nginx `192MB`，总峰值 `<= 2.7GB`，预留充足内核与页缓存余量）：

```bash
cp .env.example .env
# 编辑 .env 填入强密码与 AI_DASHSCOPE_API_KEY
docker compose up -d --build
```

---

## 4. 自动化测试套件

后端内置 8 个单元与真实中间件集成测试套件，覆盖数据库中文注释完整性、JSONB 映射、Sa-Token Redis 会话、双路混合检索 20 题评测、防爆破与 Lua 原子配额、以及多智能体端到端流式调研：

```bash
cd backend
mvn test
```

---

## 5. 简历项目经验参考表述（可直接复用）

> **项目名称**：DeepSight（深见）— 基于 Spring AI Alibaba 的多智能体深度调研与私域知识工作台  
> **技术栈**：Java 17 / Spring Boot 4 / Spring AI Alibaba (`StateGraph` & `ReactAgent`) / PostgreSQL (`pgvector` + `pg_trgm`) / Redis Lua / Sa-Token / React 19 + TypeScript  
> **核心职责与技术成果**：
> 1. **有状态多智能体编排与人机协同（HITL）**：基于 `StateGraph` 与 `PostgresSaver` 构建 `Planner -> PlanReview -> ParallelResearch (KB + Web ReactAgents) -> Critic -> Writer` 状态图；将人工审批中断点与 `Critic` 自反思条件回跳解耦，解决检查点提交与前端恢复的竞态问题，并通过 `SSE + 轨迹事件快照回放` 实现断线无损重连。
> 2. **双路 RRF 混合检索（Hybrid RAG）与量化评测**：设计基于 Markdown 标题面包屑注入的结构化分块与 `SHA-256` 增量向量化管线；融合 `pgvector` HNSW 语义检索与 `pg_trgm` GIN 三元组关键词检索（`RRF k=60`），在自建 20 题技术基准集上将 `Top-4 HitRate` 从纯向量的 **90.0%** 提升至 **95.0%**，`MRR` 从 **0.875** 提升至 **0.925**（专有类名/配置项召回率 **100%**）。
> 3. **零幻觉引用溯源与提示词注入隔离**：构建会话级线程安全编号证据池，对公网与私域证据统一去重编号 `[1..N]` 并使用 `<reference_data>` 标签隔离不可信外部文本，消除大模型编造 URL 幻觉，支持报告角标与右侧证据卡片双向联动溯源。
> 4. **公网高可用安全护栏与成本治理**：基于 Redis Lua 脚本实现“全站日 Token 熔断 + 账号 + 可信客户端 IP”五维原子配额预留，结合原生 `ModelInterceptor` 精准计量多轮工具调用 Token 消耗；落地 DNS 级防 SSRF 网页抓取守卫，并在 2C4G 云主机完成全栈容器化限额部署。
