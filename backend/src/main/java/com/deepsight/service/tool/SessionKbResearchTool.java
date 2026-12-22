package com.deepsight.service.tool;

import com.deepsight.service.CitationPoolService;
import com.deepsight.service.KnowledgeService;
import com.deepsight.service.SessionEventHub;
import com.deepsight.vo.CitationVO;
import com.deepsight.vo.KbChunkHitVO;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 会话级私域知识库检索工具（绑定单次调研会话上下文，供 kb_researcher ReactAgent 调用）：
 * 自动将命中的知识切片登记至会话编号引用池 [1..N]，并推送 TOOL_CALL 轨迹事件。
 */
public class SessionKbResearchTool {

    private final Long sessionId;
    private final String sessionNo;
    private final KnowledgeService knowledgeService;
    private final CitationPoolService citationPoolService;
    private final SessionEventHub eventHub;
    private final AtomicInteger toolCalls = new AtomicInteger(0);

    public SessionKbResearchTool(
            Long sessionId,
            String sessionNo,
            KnowledgeService knowledgeService,
            CitationPoolService citationPoolService,
            SessionEventHub eventHub) {
        this.sessionId = sessionId;
        this.sessionNo = sessionNo;
        this.knowledgeService = knowledgeService;
        this.citationPoolService = citationPoolService;
        this.eventHub = eventHub;
    }

    /**
     * 在私域知识库中执行混合检索并返回带 [n] 引用编号的参考语料。
     */
    @Tool(description = "在 DeepSight 私域技术知识库中执行向量与关键词 RRF 混合检索，返回已分配 [n] 引用编号的权威切片")
    public String searchPrivateKnowledge(
            @ToolParam(description = "具体的技术检索问题或核心专有名词，单次聚焦一个技术点") String query) {
        if (toolCalls.incrementAndGet() > 4) {
            return "已达到本轮私域知识库工具调用上限，请基于已有证据总结。";
        }
        long t0 = System.currentTimeMillis();
        List<KbChunkHitVO> hits = knowledgeService.searchHybridRrf(query, null, 3);
        long costMs = System.currentTimeMillis() - t0;

        eventHub.recordAndPublishTrace(
                sessionId, sessionNo, "kb_researcher", "TOOL_CALL",
                Map.of("tool", "searchPrivateKnowledge", "query", query, "hitCount", hits.size()),
                0, costMs
        );

        if (hits.isEmpty()) {
            return "私域知识库未命中相关内容。";
        }
        StringBuilder out = new StringBuilder("<reference_data>\n");
        for (KbChunkHitVO hit : hits) {
            CitationVO cite = citationPoolService.registerOrReuse(
                    sessionId, sessionNo, "KB",
                    hit.getTitle(), hit.getDocCode(), hit.getBreadcrumb(),
                    hit.getContent(), hit.getScore()
            );
            out.append("[").append(cite.getCiteIndex()).append("] ")
                    .append(hit.getTitle()).append("（").append(hit.getBreadcrumb()).append("）：\n")
                    .append(hit.getContent()).append("\n\n");
        }
        out.append("</reference_data>");
        return out.toString();
    }
}
