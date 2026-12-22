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

### 方式二：Docker Compose 一键部署

编排文件只包含 `backend` 与 `gateway`（Nginx），PostgreSQL（需含 `pgvector`、`pg_trgm`）与 Redis 使用服务器上已有的实例。容器内存限额：后端 JVM `-Xmx768m` / 容器 `1152MB` + Nginx `192MB`。

```bash
cp .env.example .env
# 编辑 .env：填入 PG/Redis 连接信息、强密码与 AI_DASHSCOPE_API_KEY
# 注意：PG/Redis 在同一台宿主机时，主机名须写 host.docker.internal，不能写 127.0.0.1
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