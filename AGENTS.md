# DeepSight（深见）工程规范与开发指南（AGENTS.md）

本文件是 `deepsight` 仓库的唯一工程约定基线（配合设计文档 `/Users/jchan/code/agent_work/doc/DeepSight_设计文档_V1.0.md` 使用）。在此仓库中进行需求分析、编码、测试与部署时，必须严格遵守以下规则。

---

## 1. 项目定位与技术基线

- **产品定位**：面向复杂技术与行业课题的多智能体深度调研与私域知识工作台（Plan-and-Execute + HITL 大纲确认 + 全网/私域并行取证 + Critic 自反思循环 + 编号证据池零幻觉溯源撰稿）。
- **已锁定并实测通过的技术版本**（禁止随意升降级）：
  - **后端核心**：JDK 17 + Spring Boot `4.2.1`（默认 JSON 库为 **Jackson 3** `tools.jackson.*`）
  - **AI 与多智能体编排**：Spring AI `2.1.1` + Spring AI Alibaba `2.1.0.1`（`spring-ai-alibaba-starter-dashscope`、`spring-ai-alibaba-agent-framework`、`spring-ai-alibaba-graph-core`、`spring-ai-starter-vector-store-pgvector`）
  - **数据存储与迁移**：PostgreSQL 16（`pgvector` HNSW + `pg_trgm` GIN）+ MyBatis-Plus `3.5.19` + Flyway
  - **鉴权与配额**：`sa-token-spring-boot4-starter:1.46.0` + `sa-token-redis-template:1.46.0` + `sa-token-jackson3:1.46.0` + Redis 7.4（Lua 原子双层配额）+ `BCryptPasswordEncoder`
  - **前端工作台**：React 19 + TypeScript 5.8 + Vite 6 + Tailwind CSS v4 + `react-markdown`（Liquid Glass 光学导航控制层 + 高对比度阅读纸张层双平面架构）
  - **模型规格**：对话模型默认 `qwen-plus`（兼容环境变量无感切换），文本嵌入模型固定 `text-embedding-v3`（**1024 维**，单批次最多 10 条）。

---

## 2. 代码架构与编码铁律

### 2.1 经典 MVC 三层架构（单向调用）
包根路径：`com.deepsight`，严格保持单向依赖 **`controller` → `service` → `mapper`**：
- `controller/`：仅负责接收 `dto`、`@Valid` 参数校验、调用 `service`、包装返回 `Result<T>`（载荷统一用 `vo`）。**严禁在 Controller 中编写业务逻辑或直接注入 Mapper**。
- `service/`：承载业务逻辑、`@Transactional` 事务、鉴权与配额校验；多智能体核心实现放在子包（`service/graph`、`service/tool`、`service/hook`）。**严禁直接把数据库 `Entity` 原样返回给 Controller（避免泄露 `passwordHash` 等敏感字段）**。
- `mapper/`：继承 MyBatis-Plus `BaseMapper<T>`。
- `entity/`、`dto/`、`vo/`、`config/`、`common/`：按职责归类，禁止跨层混用。

### 2.2 纯 POJO 规范（严禁使用 Java `record`）
- 仓库内所有实体类、请求入参（`dto`）、视图出参（`vo`）、配置属性、图状态对象及测试辅助类，**一律使用标准 Java `class`（POJO）配合 Lombok（`@Data`、`@NoArgsConstructor`、`@AllArgsConstructor`）**。
- **严禁在任何主代码或测试代码中使用 `record` 关键字**（既保证代码风格统一，也确保 Jackson 3、`PostgresSaver` 快照反序列化与 MyBatis 反射兼容无虞）。

### 2.3 中文注释强制要求
- **数据库层**：Flyway 迁移脚本中每一张自建表、每一个字段都必须编写清晰的中文 `COMMENT ON TABLE` / `COMMENT ON COLUMN`，枚举/状态类字段必须在注释中列出全部合法取值与业务含义。`SchemaCommentTest` 会扫描 `pg_description`，缺任何注释将直接导致构建失败。
- **Java 代码层**：
  - 所有类必须有中文类级 Javadoc；
  - `entity`、`dto`、`vo`、`*Properties` 中的**每一个字段**都必须有中文注释；
  - `service` 公共方法写明用途、关键参数与业务异常语义；`controller` 接口方法写明接口用途；
  - 复杂业务意图必须注释说明“为什么这样做”，不写复述代码字面意思的废话注释。

---

## 3. 框架关键踩坑与工程解决方案（M0~M2 全量实测沉淀）

1. **Jackson 3 与 MyBatis-Plus JSONB 处理**
   - Spring Boot 4 默认使用 `tools.jackson.databind.ObjectMapper`。**禁止使用 MyBatis-Plus 自带的 `JacksonTypeHandler`**（内部绑定 Jackson 2）。
   - 所有 PostgreSQL `JSONB` 字段必须继承 `com.deepsight.common.JsonbTypeHandler<T>` 定义具体类型子类，并在实体类开启 `@TableName(value = "...", autoResultMap = true)`。
2. **Sa-Token + Redis + Jackson 3 反序列化白名单**
   - `SaJsonTemplateForJackson3` 默认启用多态类型白名单校验。凡是写入 `StpUtil.getSession()` 存入 Redis 的自定义 POJO（如 `UserVO`），**必须实现 `cn.dev33.satoken.json.SaJsonType` 与 `Serializable`，并登记到 `src/main/resources/META-INF/satoken/sa-json-type.list`**。
3. **`DashScopeHttpTransport` 私有 Netty UDP DNS 解析超时修复（`HttpClientConfig`）**
   - `spring-ai-alibaba-dashscope:2.1.0.1` 在 `DashScopeHttpTransport` 内部自建了私有 Reactor Netty `HttpClient`，绕过了 Spring Boot 的 `RestClientCustomizer` 且默认使用 Netty 裸 UDP DNS 解析器，在 macOS / 容器环境下极易触发间歇性 5s `DnsNameResolverTimeoutException`。
   - **解决方案**：在 `HttpClientConfig` 中通过 `BeanPostProcessor` 为 `DashScopeHttpTransport` 底层 `HttpClient` 注入 `DefaultAddressResolverGroup.INSTANCE`（复用操作系统原生 DNS 缓存）。
4. **`ReactAgent` 计量拦截器与 `DashScopeChatOptions` 类型强绑定**
   - 若把自定义 `ChatModel` 包装类直接传给 `ReactAgent.builder().model(...)`，`AgentLlmNode` 无法识别出 `DashScopeChatModel`，会退化构造 `DefaultChatOptions`，进而导致 `DashScopeChatModel.createRequest` 抛出 `ClassCastException`。
   - **解决方案**：向 `ReactAgent.builder().model(chatModel)` 传入原生 `DashScopeChatModel`，通过 Spring AI Alibaba 原生的 `ModelInterceptor`（`SessionMeteredChatModel.asModelInterceptor()`）拦截并精准计量每次工具推理的调用次数与 Token 消耗。
5. **`StateGraph` 人工中断（HITL）与 Checkpoint 事务提交竞态防护**
   - **禁止将 `interruptBefore` 直接挂在会被 `critic` 条件边回跳重入的 `parallel_research` 节点上**；必须保留独立的 `plan_review` 节点承接中断。
   - **禁止在 `planner` 节点内部提前将数据库状态改为 `WAITING_APPROVAL`**：因为此时 `PostgresSaver` 尚未提交 `plan_review` 检查点，前端收到事件后立即点击“确认大纲”会产生 ~100ms 竞态找不到检查点。必须在 `compiledGraph.invoke()` 返回（检查点已持久化）之后，再更新会话为 `WAITING_APPROVAL` 并推送 `plan_ready` SSE 事件。
6. **Agentic RAG 工具枚举幻觉防护与 SSRF 防御**
   - 工具入参若暴露自由文本 `category` 过滤，大模型在自主探索时极易编造不存在的分类名导致召回为空；`KnowledgeSearchTool` / `SessionKbResearchTool` 统一跨全库混合检索，由 `pg_trgm` + 向量 RRF 自然排序。
   - 外部网页抓取统一经 `SafeUrlGuard` 校验协议与 DNS 解析后的全部 IP，严防 `localhost`、内网网段及云元数据地址（`169.254.169.254` / `100.100.100.200`）SSRF 攻击，并禁止自动跟随重定向绕过。

---

## 4. 安全、配额与运维底线

- **零密钥入库**：数据库密码、Redis 密码、DashScope API Key、联网搜索 Key、管理员初始密码以及真实云服务器公网 IP，**严禁硬编码进源码、`application.yml` 默认值或测试代码**；本地开发通过未跟踪的 `.env` 注入，仓库仅保留 `.env.example`。
- **真实客户端 IP 提取**：仅当连接来源属于 `deepsight.quota.trusted-proxies` 时才读取反向代理覆写的 `X-Real-IP`，严禁信任客户端伪造的 `X-Forwarded-For`；IPv6 地址统一按 `/64` 前缀归并计数。
- **两级配额预留**：除 `ADMIN` 角色外，发起调研与追问前必须通过 Redis Lua 脚本原子校验并预留“账号每日额度 + IP 每日额度 + 全站日 Token 熔断阈值”，超额返回 HTTP `429` 并引导零成本体验精选回放。
- **Git 操作规范**：未经用户明确指令，**严禁自动执行 `git commit`、`git push`、`git reset`**。

---

## 5. 常用构建与验证命令

```bash
# 1. 后端全量单元与集成测试（在 deepsight/backend 下执行）
cd /Users/jchan/code/agent_work/deepsight/backend
mvn test

# 2. 前端类型检查与生产构建（在 deepsight/frontend 下执行）
cd /Users/jchan/code/agent_work/deepsight/frontend
npm run build

# 3. 2C4G 云服务器一键容器化启动（在 deepsight 根目录下准备 .env 后执行）
cd /Users/jchan/code/agent_work/deepsight
docker compose up -d --build
```
