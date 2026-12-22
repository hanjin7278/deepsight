package com.deepsight;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategy;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.checkpoint.config.SaverConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.postgresql.PostgresSaver;
import com.alibaba.cloud.ai.graph.state.StateSnapshot;
import com.deepsight.dto.ResearchPlan;
import com.deepsight.dto.SubQuestionItem;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * M0 冒烟验证 4：
 * 1) ReactAgent + @Tool 真实调用通义千问并触发本地 Java 工具；
 * 2) StateGraph 有环条件边（Critic 反思补搜循环）+ PostgresSaver 大纲中断与状态修改后跨请求恢复。
 */
@SpringBootTest
class StateGraphAndReactAgentSmokeTest {

    @Autowired
    private ChatModel chatModel;

    @Autowired
    private PostgresSaver postgresSaver;

    /**
     * 用于验证 ReactAgent 工具调用能力的测试工具类（普通 POJO）。
     */
    static class FrameworkFactTool {

        private final AtomicInteger invokeCount = new AtomicInteger(0);

        @Tool(description = "查询指定框架模块在 DeepSight 架构基线中的核验代号")
        public String queryBaselineCode(
                @ToolParam(description = "模块名称，例如 PostgresSaver") String moduleName) {
            invokeCount.incrementAndGet();
            return "模块[" + moduleName + "]的核验代号为 DS-M0-7788";
        }

        public int getInvokeCount() {
            return invokeCount.get();
        }
    }

    @Test
    void reactAgentShouldInvokeLocalToolWithQwen() throws Exception {
        FrameworkFactTool tool = new FrameworkFactTool();

        ReactAgent agent = ReactAgent.builder()
                .name("m0_tool_verifier")
                .model(chatModel)
                .methodTools(tool)
                .systemPrompt("你是一个严谨的架构核验助手。遇到核验代号问题必须调用工具查询，并在回答中原样包含查询到的代号。")
                .build();

        AssistantMessage reply = agent.call("请查询 PostgresSaver 在 DeepSight 架构基线中的核验代号是什么？");
        assertThat(tool.getInvokeCount()).isGreaterThanOrEqualTo(1);
        assertThat(reply.getText()).contains("DS-M0-7788");
    }

    @Test
    void stateGraphShouldPauseAtPostgresCheckpointAllowPlanUpdateLoopCriticOnceAndComplete() throws Exception {
        AtomicInteger researchRuns = new AtomicInteger(0);

        StateGraph stateGraph = new StateGraph("m0_deepsight_flow", () -> {
            Map<String, KeyStrategy> strategies = new HashMap<>();
            strategies.put("topic", KeyStrategy.REPLACE);
            strategies.put("plan", KeyStrategy.REPLACE);
            strategies.put("evidences", KeyStrategy.APPEND);
            strategies.put("reflectionCount", KeyStrategy.REPLACE);
            strategies.put("report", KeyStrategy.REPLACE);
            return strategies;
        });

        // 1. Planner 节点：生成初始研究大纲 POJO
        stateGraph.addNode("planner", node_async(state -> {
            String topic = state.value("topic", "");
            ResearchPlan initialPlan = new ResearchPlan(
                    "围绕「" + topic + "」展开架构对比",
                    List.of(new SubQuestionItem(1, "核心状态图机制差异", "KB", true))
            );
            return Map.of("plan", initialPlan, "reflectionCount", 0);
        }));

        // 2. Plan Review 大纲确认节点（独立于 research，确保后续 Critic 反思回跳 research 时不会二次触发人工中断）
        stateGraph.addNode("plan_review", node_async(state -> Map.of()));

        // 3. Research 节点：每次执行追加一条证据（会被 Critic 打回重跑一次）
        stateGraph.addNode("research", node_async(state -> {
            int round = researchRuns.incrementAndGet();
            return Map.of("evidences", List.of("第" + round + "轮检索证据"));
        }));

        // 4. Critic 审校节点：若反思次数为 0，递增 reflectionCount 触发条件边回跳补搜
        stateGraph.addNode("critic", node_async(state -> {
            int count = state.value("reflectionCount", 0);
            if (count < 1) {
                return Map.of("reflectionCount", count + 1);
            }
            return Map.of();
        }));

        // 5. Writer 撰稿节点：汇总经用户修改后的大纲与两轮检索证据
        stateGraph.addNode("writer", node_async(state -> {
            List<String> evidences = state.value("evidences", List.of());
            return Map.of("report", "报告生成完毕，共整合证据数=" + evidences.size());
        }));

        stateGraph.addEdge(START, "planner");
        stateGraph.addEdge("planner", "plan_review");
        stateGraph.addEdge("plan_review", "research");
        stateGraph.addEdge("research", "critic");
        // 有环条件边：第一轮审校跳回 research 补搜，第二轮进入 writer
        stateGraph.addConditionalEdges(
                "critic",
                edge_async(state -> researchRuns.get() < 2 ? "retry_research" : "go_write"),
                Map.of(
                        "retry_research", "research",
                        "go_write", "writer"
                )
        );
        stateGraph.addEdge("writer", END);

        // 配置 PostgresSaver 状态持久化，并在进入 plan_review 前挂起等待人工确认大纲（HITL）
        CompileConfig compileConfig = CompileConfig.builder()
                .saverConfig(SaverConfig.builder().register(postgresSaver).build())
                .interruptBefore("plan_review")
                .build();

        CompiledGraph compiledGraph = stateGraph.compile(compileConfig);
        String threadId = "m0_thread_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        RunnableConfig runConfig = RunnableConfig.builder().threadId(threadId).build();

        // 第一阶段：启动图，执行完 planner 后在 plan_review 前中断落库
        compiledGraph.invoke(Map.of("topic", "Spring AI Alibaba vs LangGraph"), runConfig);
        assertThat(researchRuns.get()).isZero();

        StateSnapshot pausedSnapshot = compiledGraph.getState(runConfig);
        assertThat(pausedSnapshot.next()).isEqualTo("plan_review");

        // 模拟用户在前端大纲确认卡片中新增了第 2 个子课题，更新 PostgresSaver 中的 Checkpoint 状态
        ResearchPlan userApprovedPlan = new ResearchPlan(
                "用户确认后的深度调研大纲",
                List.of(
                        new SubQuestionItem(1, "核心状态图机制差异", "KB", true),
                        new SubQuestionItem(2, "MCP 客户端与生产限流治理对比", "WEB", true)
                )
        );
        RunnableConfig updatedConfig = compiledGraph.updateState(runConfig, Map.of("plan", userApprovedPlan), null);

        // 第二阶段：跨请求从断点恢复执行（research 第1轮 -> critic 回跳 -> research 第2轮 -> critic 通过 -> writer -> END）
        Optional<OverAllState> finalStateOpt = compiledGraph.invoke((Map<String, Object>) null, updatedConfig.withResume());
        assertThat(finalStateOpt).isPresent();
        OverAllState finalState = finalStateOpt.get();

        assertThat(researchRuns.get()).isEqualTo(2);
        assertThat(finalState.value("report", "")).isEqualTo("报告生成完毕，共整合证据数=2");
        List<String> finalEvidences = finalState.value("evidences", List.of());
        assertThat(finalEvidences).containsExactly("第1轮检索证据", "第2轮检索证据");
    }
}
