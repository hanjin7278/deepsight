package com.deepsight.service.tool;

import com.deepsight.service.KnowledgeService;
import com.deepsight.vo.KbChunkHitVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 暴露给知识库研究员 ReactAgent 调用的私域知识库混合检索工具（Agentic RAG Tool）。
 * 注意：工具层默认跨全量分类检索，避免大模型自造未定义的分类枚举值导致误过滤为空结果。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeSearchTool {

    private final KnowledgeService knowledgeService;

    /**
     * 在私域知识库中执行双路 RRF 混合检索。
     */
    @Tool(description = "在 DeepSight 私域技术知识库中执行向量与关键词 RRF 混合检索，返回带文档标题与章节面包屑的权威参考切片")
    public List<KbChunkHitVO> searchKnowledge(
            @ToolParam(description = "具体的技术检索问题或核心专有名词，例如 'interruptBefore plan_review 节点设计' 或 'StateGraph 条件边'") String query) {
        List<KbChunkHitVO> hits = knowledgeService.searchHybridRrf(query, null, 4);
        log.info("Agentic RAG 工具检索: query='{}', 命中切片数={}", query, hits.size());
        return hits;
    }
}
