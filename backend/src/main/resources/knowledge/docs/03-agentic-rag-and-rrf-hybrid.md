---
docCode: agentic-rag-and-rrf-hybrid
title: 企业级 Agentic RAG 落地实践：章节切分、HNSW 与 RRF 混合检索
category: RAG_PRACTICE
---
# 企业级 Agentic RAG 落地实践

## 结构化章节切分与面包屑溯源

传统固定长度字符切分容易把一个完整的架构章节或配置示例拦腰截断，导致检索出的片段丢失上下文主语。推荐采用两级结构化切分策略：
1. **一级标题边界切分**：解析 Markdown 的 `#`、`##`、`###` 标题层级，组装形如 `文档标题 > 二级章节 > 三级小节` 的面包屑字符串写入切片元数据 `metadata.breadcrumb`。
2. **二级滑窗保底切分**：仅当单个小节正文超过阈值（如 600~800 字符）时，才按段落边界附带 80~120 字符重叠区进行二次切分，并且每个子切片均继承完整的 `doc_code`、`title`、`category` 与 `breadcrumb` 元数据。

## 为什么纯向量检索必须升级为双路混合检索

稠密向量嵌入模型（如 DashScope `text-embedding-v3` 1024 维向量配合 `pgvector` HNSW 余弦索引 `vector_cosine_ops`）擅长捕捉同义词与语义相似表达，但对精确类名、配置项、错误码及缩写词（例如 `SaJsonTemplateForJackson3`、`gin_trgm_ops`、`X-Accel-Buffering`）存在明显的语义稀释现象。

在同一实例的 PostgreSQL 16 中，无需额外部署 Elasticsearch，即可通过 `pgvector` + `pg_trgm` 实现双路混合召回：
- **语义召回路**：通过 `PgVectorStore` 执行余弦相似度检索，召回 Top-K 候选集；
- **关键词召回路**：基于 `pg_trgm` 的 GIN 三元组索引（`gin_trgm_ops`）与提取出的中英文关键词词项，执行大小写不敏感匹配与 `word_similarity` 排序，精准命中专有名词。

## RRF（倒排秩融合）重排算法与量化评测

由于向量余弦相似度与关键词匹配分数的量纲不同，直接线性加权容易失衡。工业界通用方案是采用 **Reciprocal Rank Fusion（RRF，倒排秩融合）**：
计算公式为 `RRF_Score(d) = 1 / (k + rank_vector(d)) + 1 / (k + rank_keyword(d))`，其中平滑常数 `k` 通常取 `60`。某切片只要在语义路与关键词路同时靠前，其融合得分就会显著跃升；即便语义路漏召了罕见类名，关键词路排名第 1 的结果也能稳定进入最终 Top-4。

RAG 调优必须依赖固定评测基准集，核心离线指标包括：
- **Hit@K（前 K 命中率）**：标准答案文档出现在返回前 K 条切片中的问题占比；
- **MRR（平均倒数排名，Mean Reciprocal Rank）**：首个命中正确文档排名的倒数均值，越接近 1 说明正确依据排位越靠前。
