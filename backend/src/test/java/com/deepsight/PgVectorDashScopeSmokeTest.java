package com.deepsight;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M0 冒烟验证 3：Spring AI PgVectorStore + DashScope text-embedding-v3（1024 维）写入、语义检索与元数据过滤验证。
 */
@SpringBootTest
class PgVectorDashScopeSmokeTest {

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private VectorStore vectorStore;

    @Test
    void shouldEmbedStoreAndSearchWithMetadataFilterInPgVector() {
        String batchTag = "m0_vec_" + UUID.randomUUID().toString().substring(0, 8);
        String id1 = UUID.randomUUID().toString();
        String id2 = UUID.randomUUID().toString();

        Document docGraph = new Document(
                id1,
                "Spring AI Alibaba 的 StateGraph 配合 PostgresSaver 可以将中断节点状态持久化到 PostgreSQL，支持人工确认大纲后跨请求恢复执行。",
                Map.of(
                        "batch_tag", batchTag,
                        "doc_code", "spring-ai-alibaba-graph",
                        "breadcrumb", "StateGraph 图编排 > 断点持久化与恢复"
                )
        );
        Document docRedis = new Document(
                id2,
                "Sa-Token 结合 Redis 与 Lua 脚本可以实现用户与客户端 IP 双层每日大模型调用配额的原子预留控制。",
                Map.of(
                        "batch_tag", batchTag,
                        "doc_code", "satoken-quota-guide",
                        "breadcrumb", "安全与限流 > Redis Lua 原子配额"
                )
        );

        vectorStore.add(List.of(docGraph, docRedis));

        try {
            List<Document> hits = vectorStore.similaritySearch(
                    SearchRequest.builder()
                            .query("如何把图编排的中断状态保存到数据库并在审批后继续运行？")
                            .topK(2)
                            .similarityThreshold(0.3)
                            .filterExpression("batch_tag == '" + batchTag + "'")
                            .build()
            );

            assertThat(hits).isNotEmpty();
            assertThat(hits.get(0).getMetadata().get("doc_code"))
                    .isEqualTo("spring-ai-alibaba-graph");
            assertThat(hits.get(0).getText()).contains("PostgresSaver");
        } finally {
            vectorStore.delete(List.of(id1, id2));
        }
    }
}
