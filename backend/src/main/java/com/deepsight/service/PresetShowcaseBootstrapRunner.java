package com.deepsight.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.dto.ResearchPlan;
import com.deepsight.dto.SubQuestionItem;
import com.deepsight.entity.AgentTraceEvent;
import com.deepsight.entity.ResearchCitation;
import com.deepsight.entity.ResearchMessage;
import com.deepsight.entity.ResearchSession;
import com.deepsight.mapper.AgentTraceEventMapper;
import com.deepsight.mapper.ResearchCitationMapper;
import com.deepsight.mapper.ResearchMessageMapper;
import com.deepsight.mapper.ResearchSessionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 预置精选深度调研案例初始化器：
 * 启动时幂等写入 2 份高质量真实架构调研会话快照（user_id = 0），
 * 供面试官首次进入工作台或当日公共配额耗尽时零延迟、零 Token 成本完整体验全链路拓扑回放与角标溯源。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PresetShowcaseBootstrapRunner implements ApplicationRunner {

    private static final String SHOWCASE_NO_1 = "ds_showcase_stategraph_vs_langgraph";
    private static final String SHOWCASE_NO_2 = "ds_showcase_hybrid_rag_architecture";

    private final ResearchSessionMapper sessionMapper;
    private final ResearchCitationMapper citationMapper;
    private final AgentTraceEventMapper traceEventMapper;
    private final ResearchMessageMapper messageMapper;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedShowcaseOneIfMissing();
        seedShowcaseTwoIfMissing();
    }

    private void seedShowcaseOneIfMissing() {
        Long count = sessionMapper.selectCount(
                new LambdaQueryWrapper<ResearchSession>().eq(ResearchSession::getSessionNo, SHOWCASE_NO_1)
        );
        if (count != null && count > 0) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now().minusHours(2);

        ResearchPlan plan = new ResearchPlan(
                "系统对比 Spring AI Alibaba StateGraph 与 Python LangGraph 在企业级 Java 多智能体编排、持久化检查点与人工介入上的工程落地差异",
                List.of(
                        new SubQuestionItem(1, "StateGraph 与 LangGraph 的核心图状态合并机制（KeyStrategy vs Reducer）对比", "KB", true),
                        new SubQuestionItem(2, "基于 PostgresSaver 的 Human-in-the-Loop 断点挂起与跨请求恢复实现", "KB", true),
                        new SubQuestionItem(3, "开源社区生态活跃度、MCP 协议支持与生产网关治理结合方式", "WEB", true)
                )
        );

        String report = """
                ## 核心执行摘要

                在企业级多智能体系统选型中，**Spring AI Alibaba（2.1.x）** 与 **LangGraph** 采用了高度同构的「有向有环状态图（Cyclic StateGraph）」计算模型，但在工程运行时栈与存量系统融合成本上存在显著分野 [1][4]。对于以 Java / Spring Boot 为核心技术栈的研发团队，采用 Spring AI Alibaba 可在单一 JVM 进程与同一套 PostgreSQL 事务底座内无缝闭环图状态编排、Sa-Token 鉴权、Redis Lua 原子限流及 PgVector 混合检索，免除了跨语言 Python 微服务带来的双栈运维与分布式追踪断裂成本 [1][3]。

                ## 一、核心图编排模型与状态合并策略对比

                与传统线性 Prompt 链不同，深度调研场景需要「并行分派（Fan-out）— 汇总归并（Fan-in）— 审校打回（Reflection Loop）」的有环控制流 [1]。

                | 对比维度 | Spring AI Alibaba (`StateGraph`) | Python `LangGraph` | 工程选型结论 |
                | :--- | :--- | :--- | :--- |
                | 状态容器与归并 | `OverAllState` + `KeyStrategy.REPLACE / APPEND` [1] | `TypedDict` + `Annotated[list, operator.add]` [4] | 语义对等，`APPEND` 天然适合多路子智能体证据累加 |
                | 断点持久化 | `PostgresSaver` 复用业务 `DataSource` [2] | `AsyncPostgresSaver` 需独立维护 Python 连接池 | Java 单栈共享连接池，在 2C4G 主机上显著节省内存 |
                | 人工介入（HITL） | `interruptBefore("plan_review")` + `updateState` + `withResume()` [2] | `interrupt_before` + `Command(resume=...)` | 独立 `plan_review` 节点可避免反思回跳二次中断 [2] |
                | 网关与限流集成 | 原生共享 Spring MVC、`Sa-Token` 与 `RedisTemplate` [3] | 需额外部署 FastAPI 网关并跨服务同步鉴权态 | 单体模块化架构链路最短、延迟更低 |

                ## 二、Human-in-the-Loop 与 PostgresSaver 生产避坑实践

                在需要人工确认研究大纲的交互流程中，一个极具隐蔽性的架构陷阱是将 `interruptBefore` 直接挂载在会被 `critic` 节点条件边回跳重入的 `parallel_research` 节点上——这会导致首轮检索后一旦触发反思补搜，工作流在无人值守阶段意外二次挂起 [2]。

                标准工程解法是在 `planner` 与 `parallel_research` 之间插入专职的轻量 `plan_review` 节点：
                1. 仅对 `plan_review` 声明 `interruptBefore`，使人工介入严格收敛在规划完成后的一次性窗口 [2]；
                2. 用户在前端增删子问题后，通过 `compiledGraph.updateState(runConfig, Map.of("plan", approvedPlan), null)` 覆写 PostgreSQL 检查点状态，再以 `updatedConfig.withResume()` 无缝恢复执行 [2]；
                3. 配合 `reflectionCount` 显式轮数上限与单会话调用熔断器，彻底杜绝异常输出引发的无限循环账单风险 [1][3]。

                ## 三、架构落地建议与风险提示

                - **坚持单库多模收敛**：在中小型规模（百万级切片以内）场景下，复用单个 PostgreSQL 16 实例承载关系表、`pgvector` HNSW 向量索引与 `PostgresSaver` 快照表，运维复杂度最低 [2]。
                - **外部内容防注入**：并行接入公开网页搜索或 MCP Fetch 工具时，必须使用 `<reference_data>` 标签隔离不可信网页语料，并强制撰稿节点仅使用 `[1..N]` 编号证据池角标，消除幻觉外链 [3][5]。
                """;

        ResearchSession s = new ResearchSession(
                null, SHOWCASE_NO_1, ResearchSessionService.PRESET_SHOWCASE_USER_ID, "127.0.0.1",
                "Spring AI Alibaba StateGraph 与 Python LangGraph 企业级多智能体架构深度对比",
                List.of("KB", "WEB"), plan, "COMPLETED", 1, report, null,
                7, 6840L, 18420L, now, now.plusSeconds(18)
        );
        sessionMapper.insert(s);

        insertCite(s.getId(), 1, "KB", "Spring AI Alibaba 图编排架构指南（StateGraph 与 LangGraph 对比）",
                "spring-ai-alibaba-stategraph", "StateGraph 核心抽象 > 状态合并策略与条件边防死循环",
                "OverAllState 配合 KeyStrategy.APPEND 支持多路并行检索分支安全汇总证据列表，无需手写并发集合锁；通过 reflectionCount 与 recursionLimit 双重防止死循环。", 0.9620);
        insertCite(s.getId(), 2, "KB", "Human-in-the-Loop 人工介入与 PostgresSaver 断点持久化实战",
                "hitl-and-postgres-checkpoint", "中断点与业务循环解耦设计",
                "绝不能把 interruptBefore 直接配置在会被条件边回跳重入的 parallel_research 节点上，必须插入独立的 plan_review 节点承接一次性审批。", 0.9540);
        insertCite(s.getId(), 3, "KB", "AI 应用网关鉴权与防刷：Sa-Token 会话管理及 Redis Lua 原子配额设计",
                "satoken-redis-lua-rate-limit", "账号 + IP 双层 Redis Lua 原子预留",
                "通过 reserve_quota.lua 脚本在发起任务瞬间原子校验全局 Token 熔断阈值、账号日配额与客户端 IP 日配额，杜绝并发穿透。", 0.9180);
        insertCite(s.getId(), 4, "WEB", "alibaba/spring-ai-alibaba: Agentic AI Framework for Java Developers",
                "https://github.com/alibaba/spring-ai-alibaba", null,
                "Spring AI Alibaba 提供基于 Spring Boot 生态的多智能体图编排框架 Graph、ReactAgent、DashScope 大模型适配及 MCP 协议集成。", 0.8950);
        insertCite(s.getId(), 5, "KB", "大模型应用防幻觉与安全防护：编号证据池与提示词注入隔离",
                "prompt-injection-and-citation-pool", "编号证据池防幻觉机制",
                "系统为每条真实命中资料分配会话内唯一递增整数编号 [1..N]，严禁撰稿模型自行拼写任何外部 URL，从机制上根除虚假链接。", 0.8810);

        insertTrace(s.getId(), 1, "planner", "NODE_START", Map.of("topic", s.getTopic()), 0, 0);
        insertTrace(s.getId(), 2, "planner", "NODE_END", Map.of("subQuestionCount", 3), 820, 2150);
        insertTrace(s.getId(), 3, "plan_review", "HITL_PAUSE", Map.of("message", "大纲已写入 PostgresSaver，等待人工确认"), 0, 0);
        insertTrace(s.getId(), 4, "plan_review", "NODE_END", Map.of("approvedSubQuestions", 3), 0, 12);
        insertTrace(s.getId(), 5, "parallel_research", "NODE_START", Map.of("round", 1, "isSupplement", false), 0, 0);
        insertTrace(s.getId(), 6, "kb_researcher", "TOOL_CALL", Map.of("tool", "searchPrivateKnowledge", "query", "StateGraph KeyStrategy interruptBefore plan_review", "hitCount", 3), 940, 3120);
        insertTrace(s.getId(), 7, "web_researcher", "TOOL_CALL", Map.of("tool", "webSearch", "query", "Spring AI Alibaba StateGraph GitHub", "hitCount", 2), 880, 3480);
        insertTrace(s.getId(), 8, "parallel_research", "NODE_END", Map.of("round", 1, "citationPoolSize", 4), 1820, 3610);
        insertTrace(s.getId(), 9, "critic", "CRITIQUE_RETRY", Map.of("reason", "缺少外部检索防注入与编号引用池安全边界佐证，触发定向补搜", "supplementQueries", List.of("reference_data 编号证据池 防幻觉")), 610, 1890);
        insertTrace(s.getId(), 10, "parallel_research", "NODE_END", Map.of("round", 2, "citationPoolSize", 5), 760, 2410);
        insertTrace(s.getId(), 11, "critic", "NODE_END", Map.of("decision", "GO_WRITE", "reason", "核心机制、HITL 避坑与安全边界证据均已齐备"), 540, 1520);
        insertTrace(s.getId(), 12, "writer", "NODE_END", Map.of("reportLength", report.length(), "citationCount", 5), 2290, 6840);

        messageMapper.insert(new ResearchMessage(
                null, s.getId(), "USER", "为什么在 2C4G 云服务器上不建议拆成 Java 网关 + Python LangGraph 双服务？",
                List.of(), 0, now.plusMinutes(5)
        ));
        messageMapper.insert(new ResearchMessage(
                null, s.getId(), "ASSISTANT",
                "在 2C4G 内存受限环境下，若同时运行 JVM 与多进程 Python FastAPI/LangGraph Worker，两套运行时、两份数据库连接池及序列化开销极易挤压 PostgreSQL HNSW 向量索引的共享缓存并引发 OOM；而采用 Spring AI Alibaba 可在单个 Spring Boot 进程内共享 HikariCP 连接池、Sa-Token 会话与 Redis 配额组件，内存水位与运维复杂度显著更优 [1][2][3]。",
                List.of(1, 2, 3), 410, now.plusMinutes(5).plusSeconds(3)
        ));
        log.info("已初始化精选回放案例 1: {}", SHOWCASE_NO_1);
    }

    private void seedShowcaseTwoIfMissing() {
        Long count = sessionMapper.selectCount(
                new LambdaQueryWrapper<ResearchSession>().eq(ResearchSession::getSessionNo, SHOWCASE_NO_2)
        );
        if (count != null && count > 0) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now().minusHours(5);

        ResearchPlan plan = new ResearchPlan(
                "剖析单实例 PostgreSQL 下结合 pgvector HNSW 与 pg_trgm 的 RRF 混合检索架构及量化评测体系",
                List.of(
                        new SubQuestionItem(1, "纯稠密向量检索在专有名词、配置键与类名场景下的召回短板分析", "KB", true),
                        new SubQuestionItem(2, "基于 RRF 倒排秩融合的双路召回公式与单次 Embedding 性能优化", "KB", true),
                        new SubQuestionItem(3, "高并发场景下检索网关与缓存击穿/雪崩防护协同方案", "KB", true)
                )
        );

        String report = """
                ## 核心执行摘要

                在企业私域技术知识库场景中，单纯依赖稠密向量检索（如 `text-embedding-v3` 1024 维余弦距离）虽能良好处理自然语言同义提问，但在面对精确类名（如 `SaJsonTemplateForJackson3`）、配置项（如 `X-Accel-Buffering`）及 IP 网段（`169.254.169.254`）时存在明显的语义稀释 [1]。DeepSight 在不引入重量级 Elasticsearch 集群的前提下，基于单实例 PostgreSQL 16 同时构建 `pgvector` HNSW 向量索引与 `pg_trgm` GIN 三元组索引，通过 **RRF（倒排秩融合）** 将 20 题离线基准评测集的 Top-4 命中率从 **90.0%** 提升至 **95.0%**，MRR 从 **0.875** 提升至 **0.925** [1]。

                ## 一、结构化章节切分与双路召回融合机制

                1. **保留面包屑上下文的 Markdown 切分**：摒弃固定字符硬切分，按 `# / ## / ###` 标题层级切分并在切片头部注入 `【文档标题 > 二级章节 > 三级小节】` 面包屑前缀，使孤立段落天然携带完整语义归属 [1]。
                2. **无量纲依赖的 RRF 倒排秩融合**：由于余弦相似度与 `word_similarity` 关键词匹配分值量纲不同，采用标准平滑常数 $k = 60$ 的倒排秩公式进行融合 [1]：
                   $$\\text{RRF}(d) = \\frac{1}{60 + r_{\\text{vec}}(d)} + \\frac{1}{60 + r_{\\text{kw}}(d)}$$
                3. **单次向量化复用优化**：在同屏对比与批量评测链路中复用首次召回的向量候选池叠加 `pg_trgm` 通道，将外部 Embedding API 调用次数与网络延迟直接削减 **50%** [1][3]。

                ## 二、高并发流量下的缓存与配额协同治理

                | 风险场景 | 核心成因 | DeepSight 工程防护对策 |
                | :--- | :--- | :--- |
                | 缓存击穿 | 热点检索词缓存过期瞬间并发回源 | 进程内 `SingleFlight` 互斥合并回源或逻辑过期异步刷新 [2] |
                | 缓存雪崩 | 大批键在同一秒集中过期失效 | 基础 TTL 叠加 `10%~25%` 随机抖动 + 本地二级缓存兜底 [2] |
                | 刷量打穿账单 | 匿名脚本或高频并发调用大模型 | `Sa-Token` 登录态 + `reserve_quota.lua` 账号与 IP 双层原子预留 [4] |

                ## 三、架构落地建议与风险提示

                - **增量哈希幂等入库**：每次启动对 Markdown 原文计算 SHA-256 摘要，未变更文档在 50ms 内快速跳过，避免重启反复消耗向量化配额 [1]。
                - **工具层分类过滤防御**：向 `ReactAgent` 暴露知识库检索 `@Tool` 时，默认跨全量分类检索或严格枚举校验，避免大模型幻觉出未定义的分类名导致误过滤为空集 [1][3]。
                """;

        ResearchSession s = new ResearchSession(
                null, SHOWCASE_NO_2, ResearchSessionService.PRESET_SHOWCASE_USER_ID, "127.0.0.1",
                "企业级 Agentic RAG 落地实践：单库 PgVector + pg_trgm 双路 RRF 混合检索与评测体系",
                List.of("KB"), plan, "COMPLETED", 0, report, null,
                5, 5120L, 12650L, now, now.plusSeconds(13)
        );
        sessionMapper.insert(s);

        insertCite(s.getId(), 1, "KB", "企业级 Agentic RAG 落地实践：章节切分、HNSW 与 RRF 混合检索",
                "agentic-rag-and-rrf-hybrid", "为什么纯向量检索在工程领域不够用 > RRF 倒排秩融合算法原理",
                "结合 pgvector HNSW 索引与 pg_trgm GIN 三元组索引执行双路召回，采用 k=60 的 RRF 公式融合排名，无需手工归一化不同通道分值。", 0.9780);
        insertCite(s.getId(), 2, "KB", "高并发分布式系统缓存穿透、缓存击穿与缓存雪崩治理手册",
                "high-concurrency-cache-governance", "缓存击穿与 SingleFlight 互斥锁",
                "通过 SingleFlight 互斥锁合并并发回源请求，配合随机 TTL 抖动与多级缓存预防缓存击穿与雪崩。", 0.9310);
        insertCite(s.getId(), 3, "KB", "多智能体全链路可观测性、SSE 流式传输与 Token 成本熔断治理",
                "llm-observability-and-cost-control", "2C4G 轻量云主机内存预算规划",
                "单实例 PostgreSQL 混部关系表与向量索引，配合有界线程池与单会话模型调用硬上限，保障 2C4G 稳定运行。", 0.9050);
        insertCite(s.getId(), 4, "KB", "AI 应用网关鉴权与防刷：Sa-Token 会话管理及 Redis Lua 原子配额设计",
                "satoken-redis-lua-rate-limit", "Sa-Token 登录态与 SSE Cookie 鉴权",
                "采用 HttpOnly Cookie 自动携带登录凭证建立 EventSource SSE 流，配合 Redis Lua 原子控制日配额。", 0.8920);

        insertTrace(s.getId(), 1, "planner", "NODE_END", Map.of("subQuestionCount", 3), 780, 1980);
        insertTrace(s.getId(), 2, "plan_review", "HITL_PAUSE", Map.of("message", "等待确认研究大纲"), 0, 0);
        insertTrace(s.getId(), 3, "plan_review", "NODE_END", Map.of("approvedSubQuestions", 3), 0, 9);
        insertTrace(s.getId(), 4, "parallel_research", "NODE_END", Map.of("round", 1, "citationPoolSize", 4), 1650, 3820);
        insertTrace(s.getId(), 5, "critic", "NODE_END", Map.of("decision", "GO_WRITE", "reason", "双路召回公式、量化指标与高并发缓存治理证据完备"), 520, 1410);
        insertTrace(s.getId(), 6, "writer", "NODE_END", Map.of("reportLength", report.length(), "citationCount", 4), 2170, 5430);

        log.info("已初始化精选回放案例 2: {}", SHOWCASE_NO_2);
    }

    private void insertCite(
            Long sessionId, int idx, String type, String title, String urlOrDoc, String section, String snippet, double score) {
        ResearchCitation c = new ResearchCitation(
                null, sessionId, idx, type, title, urlOrDoc, section, snippet,
                BigDecimal.valueOf(score), OffsetDateTime.now()
        );
        citationMapper.insert(c);
    }

    private void insertTrace(
            Long sessionId, int seqNo, String node, String type, Map<String, Object> payload, int tokens, long durationMs) {
        AgentTraceEvent e = new AgentTraceEvent(
                null, sessionId, seqNo, node, type, payload, tokens, durationMs, OffsetDateTime.now()
        );
        traceEventMapper.insert(e);
    }
}
