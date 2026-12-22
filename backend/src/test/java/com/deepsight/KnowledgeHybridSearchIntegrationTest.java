package com.deepsight;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.dto.KbSearchRequest;
import com.deepsight.dto.UploadDocumentRequest;
import com.deepsight.entity.KbDocument;
import com.deepsight.mapper.KbDocumentMapper;
import com.deepsight.service.KnowledgeService;
import com.deepsight.service.tool.KnowledgeSearchTool;
import com.deepsight.vo.KbChunkHitVO;
import com.deepsight.vo.KbDocumentVO;
import com.deepsight.vo.KbSearchCompareVO;
import com.deepsight.vo.RagEvalReportVO;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1 集成测试：验证预置知识库增量入库、章节面包屑切分、双路 RRF 混合检索、20 题离线基准评测及 Agentic RAG 工具调用。
 */
@Slf4j
@SpringBootTest
class KnowledgeHybridSearchIntegrationTest {

    @Autowired
    private KnowledgeService knowledgeService;

    @Autowired
    private KnowledgeSearchTool knowledgeSearchTool;

    @Autowired
    private KbDocumentMapper kbDocumentMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ChatModel chatModel;

    @Test
    void shouldSyncIncrementallyPreserveBreadcrumbsAndPassHybridBenchmark() throws Exception {
        // 1. 验证 8 篇预置私域知识文档全部处于 READY 状态，且二次增量同步零重复调用
        List<KbDocumentVO> docs = knowledgeService.listDocuments();
        assertThat(docs).hasSizeGreaterThanOrEqualTo(8);
        assertThat(docs).allMatch(d -> "READY".equals(d.getStatus()) && d.getChunkCount() >= 2);

        long t0 = System.currentTimeMillis();
        int reIndexed = knowledgeService.syncBuiltInDocuments();
        long elapsedMs = System.currentTimeMillis() - t0;
        assertThat(reIndexed).isZero();
        assertThat(elapsedMs).isLessThan(500L);

        // 2. 验证 Markdown 章节面包屑完整保留
        List<KbChunkHitVO> chunks = knowledgeService.listDocumentChunks("spring-ai-alibaba-stategraph");
        assertThat(chunks).isNotEmpty();
        assertThat(chunks).anyMatch(c -> c.getBreadcrumb().contains(">"));

        // 3. 验证 RAG 实验室同屏对比检索：包含专有类名时混合检索稳居第一
        KbSearchCompareVO compare = knowledgeService.compareSearch(
                new KbSearchRequest("SaJsonTemplateForJackson3 报多态反序列化不在白名单怎么配置 sa-json-type.list", null, 4)
        );
        assertThat(compare.getHybridHits()).isNotEmpty();
        assertThat(compare.getHybridHits().get(0).getDocCode()).isEqualTo("satoken-redis-lua-rate-limit");

        // 4. 运行 20 题基准评测集并断言 RRF 混合检索质量达标
        RagEvalReportVO report = knowledgeService.runBenchmarkEvaluation(4);
        log.info("====== DeepSight M1 RAG 20题基准评测报告 ======");
        log.info("Top-{} | 纯向量 HitRate={}, MRR={} | RRF混合 HitRate={}, MRR={}",
                report.getTopK(), report.getVectorHitRate(), report.getVectorMrr(),
                report.getHybridHitRate(), report.getHybridMrr());
        log.info("专有名词题 | 纯向量 HitRate={} | RRF混合 HitRate={}",
                report.getIdentifierVectorHitRate(), report.getIdentifierHybridHitRate());
        for (String line : report.getCaseHighlights()) {
            log.info("差异案例: {}", line);
        }

        assertThat(report.getTotalCases()).isEqualTo(20);
        assertThat(report.getHybridHitRate()).isGreaterThanOrEqualTo(0.90);
        assertThat(report.getHybridHitRate()).isGreaterThanOrEqualTo(report.getVectorHitRate());

        // 5. 验证管理员动态上传与清理闭环
        String tempDocCode = "temp-kb-" + UUID.randomUUID().toString().substring(0, 6);
        try {
            KbDocumentVO uploaded = knowledgeService.uploadAndIndex(new UploadDocumentRequest(
                    tempDocCode,
                    "临时测试私域规范",
                    "TEST_CAT",
                    "# 核心结论\n\n## 唯一暗号参数\n\n内部专属熔断参数名叫做 `DEEPSIGHT_MAGIC_FUSE_7788`，默认值为 `42`。"
            ));
            assertThat(uploaded.getChunkCount()).isEqualTo(1);
            List<KbChunkHitVO> tempHits = knowledgeService.searchHybridRrf("DEEPSIGHT_MAGIC_FUSE_7788 默认值是多少", "TEST_CAT", 2);
            assertThat(tempHits).isNotEmpty();
            assertThat(tempHits.get(0).getDocCode()).isEqualTo(tempDocCode);
        } finally {
            jdbcTemplate.update("DELETE FROM kb_vector WHERE metadata->>'doc_code' = ?", tempDocCode);
            kbDocumentMapper.delete(new LambdaQueryWrapper<KbDocument>().eq(KbDocument::getDocCode, tempDocCode));
        }

        // 6. 验证 ReactAgent 挂载 KnowledgeSearchTool 完成 Agentic RAG 回答
        ReactAgent kbAgent = ReactAgent.builder()
                .name("kb_researcher_smoke")
                .model(chatModel)
                .instruction("你是私域知识库研究员。必须先调用 searchKnowledge 工具检索后再用中文简短回答，并提及命中的文档标题。")
                .methodTools(knowledgeSearchTool)
                .build();

        AssistantMessage answer = kbAgent.call("DeepSight 为什么不能直接把 interruptBefore 挂在 research 节点上？应该加什么节点？");
        assertThat(answer.getText()).contains("plan_review");
    }
}
