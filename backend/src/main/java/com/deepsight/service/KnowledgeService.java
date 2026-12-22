package com.deepsight.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.common.BizException;
import com.deepsight.common.ErrorCode;
import com.deepsight.dto.KbSearchRequest;
import com.deepsight.dto.RagEvalCase;
import com.deepsight.dto.SectionChunk;
import com.deepsight.dto.UploadDocumentRequest;
import com.deepsight.entity.KbDocument;
import com.deepsight.mapper.KbDocumentMapper;
import com.deepsight.vo.KbChunkHitVO;
import com.deepsight.vo.KbDocumentVO;
import com.deepsight.vo.KbSearchCompareVO;
import com.deepsight.vo.RagEvalReportVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 私域知识库管理、增量向量化、双路 RRF 混合检索及离线量化评测服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    /** DashScope text-embedding-v3 单次请求最多允许 10 条文本，固定按 8 条分批写入 */
    private static final int EMBEDDING_BATCH_SIZE = 8;

    /** RRF（倒排秩融合）标准平滑常数 k = 60 */
    private static final int RRF_K = 60;

    /** 双路召回各自抓取的候选池窗口大小 */
    private static final int CANDIDATE_POOL_SIZE = 8;

    /** 提取英文/数字/IP/技术标识符词项的正则 */
    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:@=-]{2,}");

    /** 提取连续中文字符片段的正则 */
    private static final Pattern CJK_SEQUENCE_PATTERN = Pattern.compile("[\\u4e00-\\u9fa5]{2,}");

    /** 中文常见疑问与虚词停用表（避免把“为什么”“如何”当成业务关键词加分） */
    private static final Set<String> CJK_STOP_WORDS = Set.of(
            "如何", "怎么", "什么", "哪些", "为什么", "为何", "是否", "可以", "请问", "通过",
            "使用", "实现", "配置", "问题", "场景", "方案", "各自", "分别", "有哪些", "怎么配"
    );

    private final KbDocumentMapper kbDocumentMapper;
    private final MarkdownSectionChunker markdownChunker;
    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 扫描 classpath:knowledge/docs/*.md 并按内容 SHA-256 哈希执行增量入库。
     *
     * @return 本次实际新增或更新向量索引的文档篇数
     */
    public int syncBuiltInDocuments() {
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("classpath*:knowledge/docs/*.md");
            Arrays.sort(resources, Comparator.comparing(r -> r.getFilename() == null ? "" : r.getFilename()));
            int indexedCount = 0;
            for (Resource resource : resources) {
                String filename = resource.getFilename() == null ? "doc.md" : resource.getFilename();
                String raw;
                try (InputStream in = resource.getInputStream()) {
                    raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                MarkdownSectionChunker.ParsedMarkdown parsed = markdownChunker.parseFrontMatter(raw);
                String fallbackCode = filename.replaceFirst("^\\d+-", "").replaceFirst("\\.md$", "");
                String docCode = parsed.getFrontMatter().getOrDefault("docCode", fallbackCode);
                String title = parsed.getFrontMatter().getOrDefault("title", docCode);
                String category = parsed.getFrontMatter().getOrDefault("category", "GENERAL");

                if (indexIfChanged(docCode, title, category, "knowledge/docs/" + filename, parsed.getBody())) {
                    indexedCount++;
                }
            }
            return indexedCount;
        } catch (Exception ex) {
            throw new IllegalStateException("同步预置私域知识库文档失败", ex);
        }
    }

    /**
     * 管理员上传新增或覆盖更新一篇 Markdown 知识文档并立即重建该文档向量切片。
     */
    @Transactional
    public KbDocumentVO uploadAndIndex(UploadDocumentRequest request) {
        MarkdownSectionChunker.ParsedMarkdown parsed = markdownChunker.parseFrontMatter(request.getContentMd());
        String body = parsed.getBody().isBlank() ? request.getContentMd().trim() : parsed.getBody();
        indexIfChanged(
                request.getDocCode().trim(),
                request.getTitle().trim(),
                request.getCategory().trim(),
                null,
                body
        );
        KbDocument saved = kbDocumentMapper.selectOne(
                new LambdaQueryWrapper<KbDocument>().eq(KbDocument::getDocCode, request.getDocCode().trim())
        );
        return toDocumentVO(saved);
    }

    /**
     * 查询知识库文档列表。
     */
    public List<KbDocumentVO> listDocuments() {
        List<KbDocument> docs = kbDocumentMapper.selectList(
                new LambdaQueryWrapper<KbDocument>().orderByAsc(KbDocument::getId)
        );
        return docs.stream().map(this::toDocumentVO).collect(Collectors.toList());
    }

    /**
     * 查看指定文档在 kb_vector 中的全部切分片段预览。
     */
    public List<KbChunkHitVO> listDocumentChunks(String docCode) {
        return jdbcTemplate.query(
                """
                SELECT id::text AS chunk_id,
                       content,
                       metadata->>'doc_code' AS doc_code,
                       metadata->>'title' AS title,
                       metadata->>'category' AS category,
                       metadata->>'breadcrumb' AS breadcrumb
                FROM kb_vector
                WHERE metadata->>'doc_code' = ?
                ORDER BY COALESCE((metadata->>'chunk_index')::int, 0) ASC
                """,
                (rs, rowNum) -> new KbChunkHitVO(
                        rs.getString("chunk_id"),
                        rs.getString("doc_code"),
                        rs.getString("title"),
                        rs.getString("category"),
                        rs.getString("breadcrumb"),
                        rs.getString("content"),
                        1.0,
                        "STORED"
                ),
                docCode
        );
    }

    /**
     * 纯向量余弦相似度检索（Vector-Only）。
     */
    public List<KbChunkHitVO> searchVectorOnly(String query, String category, int topK) {
        SearchRequest.Builder builder = SearchRequest.builder()
                .query(query)
                .topK(Math.max(topK, 1))
                .similarityThreshold(0.15);
        if (category != null && !category.isBlank()) {
            String safeCategory = category.trim().replace("'", "");
            builder.filterExpression("category == '" + safeCategory + "'");
        }
        List<Document> docs = vectorStore.similaritySearch(builder.build());
        List<KbChunkHitVO> hits = new ArrayList<>(docs.size());
        for (Document doc : docs) {
            Map<String, Object> meta = doc.getMetadata();
            double score = doc.getScore() == null ? 0.0 : round4(doc.getScore());
            hits.add(new KbChunkHitVO(
                    doc.getId(),
                    String.valueOf(meta.getOrDefault("doc_code", "")),
                    String.valueOf(meta.getOrDefault("title", "")),
                    String.valueOf(meta.getOrDefault("category", "")),
                    String.valueOf(meta.getOrDefault("breadcrumb", "")),
                    doc.getText(),
                    score,
                    "VECTOR"
            ));
        }
        return hits;
    }

    /**
     * 向量 + PostgreSQL pg_trgm 关键词双路 RRF（倒排秩融合）混合检索。
     */
    public List<KbChunkHitVO> searchHybridRrf(String query, String category, int topK) {
        int candidateLimit = Math.max(CANDIDATE_POOL_SIZE, topK * 2);
        List<KbChunkHitVO> vecHits = searchVectorOnly(query, category, candidateLimit);
        return fuseVectorAndKeyword(query, category, topK, candidateLimit, vecHits);
    }

    /**
     * 复用已召回的向量候选集，叠加 pg_trgm 关键词通道完成 RRF 倒排秩融合（避免同屏对比与评测时重复调用 Embedding API）。
     */
    private List<KbChunkHitVO> fuseVectorAndKeyword(
            String query, String category, int topK, int candidateLimit, List<KbChunkHitVO> vecHits) {
        List<KbChunkHitVO> kwHits = searchKeywordLeg(query, category, candidateLimit);

        Map<String, KbChunkHitVO> itemById = new LinkedHashMap<>();
        Map<String, Integer> vecRankMap = new HashMap<>();
        Map<String, Integer> kwRankMap = new HashMap<>();

        for (int i = 0; i < vecHits.size(); i++) {
            KbChunkHitVO item = vecHits.get(i);
            itemById.putIfAbsent(item.getChunkId(), item);
            vecRankMap.put(item.getChunkId(), i + 1);
        }
        for (int i = 0; i < kwHits.size(); i++) {
            KbChunkHitVO item = kwHits.get(i);
            itemById.putIfAbsent(item.getChunkId(), item);
            kwRankMap.put(item.getChunkId(), i + 1);
        }

        List<KbChunkHitVO> fused = new ArrayList<>(itemById.size());
        for (Map.Entry<String, KbChunkHitVO> entry : itemById.entrySet()) {
            String chunkId = entry.getKey();
            KbChunkHitVO base = entry.getValue();
            Integer vr = vecRankMap.get(chunkId);
            Integer kr = kwRankMap.get(chunkId);

            double rrfScore = 0.0;
            if (vr != null) {
                rrfScore += 1.0 / (RRF_K + vr);
            }
            if (kr != null) {
                rrfScore += 1.0 / (RRF_K + kr);
            }
            String channel = (vr != null && kr != null) ? "BOTH" : (vr != null ? "VECTOR" : "KEYWORD");
            fused.add(new KbChunkHitVO(
                    base.getChunkId(),
                    base.getDocCode(),
                    base.getTitle(),
                    base.getCategory(),
                    base.getBreadcrumb(),
                    base.getContent(),
                    round4(rrfScore),
                    channel
            ));
        }

        fused.sort(Comparator.comparingDouble(KbChunkHitVO::getScore).reversed());
        return fused.size() > topK ? new ArrayList<>(fused.subList(0, topK)) : fused;
    }

    /**
     * RAG 实验室同屏对比接口：单次向量化并同时返回纯向量与 RRF 混合检索的结果及各自耗时。
     */
    public KbSearchCompareVO compareSearch(KbSearchRequest request) {
        int topK = request.getTopK() == null ? 4 : request.getTopK();
        int candidateLimit = Math.max(CANDIDATE_POOL_SIZE, topK * 2);

        long t0 = System.currentTimeMillis();
        List<KbChunkHitVO> vecPool = searchVectorOnly(request.getQuery(), request.getCategory(), candidateLimit);
        long vecMs = System.currentTimeMillis() - t0;
        List<KbChunkHitVO> vectorHits = vecPool.size() > topK ? new ArrayList<>(vecPool.subList(0, topK)) : vecPool;

        long t1 = System.currentTimeMillis();
        List<KbChunkHitVO> hybridHits = fuseVectorAndKeyword(
                request.getQuery(), request.getCategory(), topK, candidateLimit, vecPool
        );
        long hybMs = vecMs + (System.currentTimeMillis() - t1);

        return new KbSearchCompareVO(request.getQuery(), vectorHits, vecMs, hybridHits, hybMs);
    }

    /**
     * 运行预置 20 题基准评测集，量化对比纯向量检索与 RRF 混合检索的 Hit@K 与 MRR。
     */
    public RagEvalReportVO runBenchmarkEvaluation(int topK) {
        int k = Math.max(1, topK);
        int candidateLimit = Math.max(CANDIDATE_POOL_SIZE, k * 2);
        List<RagEvalCase> cases = loadEvalCases();
        if (cases.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到评测数据集 rag_eval_cases.json");
        }

        int vecHits = 0;
        int hybHits = 0;
        double vecReciprocalSum = 0.0;
        double hybReciprocalSum = 0.0;

        int idTotal = 0;
        int idVecHits = 0;
        int idHybHits = 0;
        List<String> highlights = new ArrayList<>();

        for (RagEvalCase c : cases) {
            List<KbChunkHitVO> vecPool = searchVectorOnly(c.getQuestion(), null, candidateLimit);
            List<KbChunkHitVO> vList = vecPool.size() > k ? vecPool.subList(0, k) : vecPool;
            List<KbChunkHitVO> hList = fuseVectorAndKeyword(c.getQuestion(), null, k, candidateLimit, vecPool);

            int vRank = findFirstDocRank(vList, c.getExpectedDocCode());
            int hRank = findFirstDocRank(hList, c.getExpectedDocCode());

            if (vRank > 0) {
                vecHits++;
                vecReciprocalSum += 1.0 / vRank;
            }
            if (hRank > 0) {
                hybHits++;
                hybReciprocalSum += 1.0 / hRank;
            }
            if ("IDENTIFIER".equalsIgnoreCase(c.getCategory())) {
                idTotal++;
                if (vRank > 0) {
                    idVecHits++;
                }
                if (hRank > 0) {
                    idHybHits++;
                }
            }
            if (vRank != hRank || vRank == 0 || hRank == 0) {
                highlights.add(String.format(
                        "%s [%s] 期望文档=%s | 纯向量排名=%s, RRF混合排名=%s",
                        c.getId(),
                        c.getCategory(),
                        c.getExpectedDocCode(),
                        vRank > 0 ? "#" + vRank : "未命中",
                        hRank > 0 ? "#" + hRank : "未命中"
                ));
            }
        }

        int n = cases.size();
        return new RagEvalReportVO(
                n,
                k,
                round4((double) vecHits / n),
                round4(vecReciprocalSum / n),
                round4((double) hybHits / n),
                round4(hybReciprocalSum / n),
                idTotal == 0 ? 0.0 : round4((double) idVecHits / idTotal),
                idTotal == 0 ? 0.0 : round4((double) idHybHits / idTotal),
                highlights
        );
    }

    /**
     * 判断文档哈希是否变化，仅在首次入库或原文变更时调用 DashScope 向量化写入。
     */
    private boolean indexIfChanged(String docCode, String title, String category, String sourcePath, String markdownBody) {
        String hash = sha256Hex(title + "\n" + category + "\n" + markdownBody);
        KbDocument existing = kbDocumentMapper.selectOne(
                new LambdaQueryWrapper<KbDocument>().eq(KbDocument::getDocCode, docCode)
        );
        Integer existingVectors = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kb_vector WHERE metadata->>'doc_code' = ?",
                Integer.class,
                docCode
        );
        if (existing != null
                && hash.equals(existing.getContentHash())
                && "READY".equals(existing.getStatus())
                && existingVectors != null
                && existingVectors > 0) {
            return false;
        }

        List<SectionChunk> chunks = markdownChunker.chunk(title, markdownBody);
        if (chunks.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "文档切分结果为空，请检查正文内容");
        }

        // 先删除该 doc_code 旧切片，确保不会残留过期片段
        jdbcTemplate.update("DELETE FROM kb_vector WHERE metadata->>'doc_code' = ?", docCode);

        List<Document> springDocs = new ArrayList<>(chunks.size());
        for (SectionChunk chunk : chunks) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("doc_code", docCode);
            metadata.put("title", title);
            metadata.put("category", category);
            metadata.put("breadcrumb", chunk.getBreadcrumb());
            metadata.put("chunk_index", chunk.getChunkIndex());
            springDocs.add(new Document(UUID.randomUUID().toString(), chunk.getContent(), metadata));
        }

        for (int start = 0; start < springDocs.size(); start += EMBEDDING_BATCH_SIZE) {
            int end = Math.min(start + EMBEDDING_BATCH_SIZE, springDocs.size());
            vectorStore.add(springDocs.subList(start, end));
        }

        OffsetDateTime now = OffsetDateTime.now();
        if (existing == null) {
            KbDocument entity = new KbDocument();
            entity.setDocCode(docCode);
            entity.setTitle(title);
            entity.setCategory(category);
            entity.setSourcePath(sourcePath);
            entity.setContentMd(markdownBody);
            entity.setContentHash(hash);
            entity.setChunkCount(springDocs.size());
            entity.setStatus("READY");
            entity.setIndexedAt(now);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            kbDocumentMapper.insert(entity);
        } else {
            existing.setTitle(title);
            existing.setCategory(category);
            if (sourcePath != null) {
                existing.setSourcePath(sourcePath);
            }
            existing.setContentMd(markdownBody);
            existing.setContentHash(hash);
            existing.setChunkCount(springDocs.size());
            existing.setStatus("READY");
            existing.setIndexedAt(now);
            existing.setUpdatedAt(now);
            kbDocumentMapper.updateById(existing);
        }
        log.info("知识库文档已完成章节切分与向量入库: docCode={}, chunks={}", docCode, springDocs.size());
        return true;
    }

    /**
     * 基于 PostgreSQL pg_trgm word_similarity 与中英文关键技术词项匹配的关键词召回路。
     */
    private List<KbChunkHitVO> searchKeywordLeg(String query, String category, int limit) {
        List<String> tokens = extractSearchTokens(query);
        StringBuilder sql = new StringBuilder();
        List<Object> params = new ArrayList<>();

        sql.append("SELECT id::text AS chunk_id, content, ")
                .append("metadata->>'doc_code' AS doc_code, ")
                .append("metadata->>'title' AS title, ")
                .append("metadata->>'category' AS category, ")
                .append("metadata->>'breadcrumb' AS breadcrumb, ")
                .append("(word_similarity(?, content)");
        params.add(query);

        for (String token : tokens) {
            // 英文类名/配置键精确子串命中给予更高权重，中文二元词项给予辅助加权
            double weight = isAsciiIdentifier(token) ? 0.45 : 0.18;
            sql.append(" + CASE WHEN content ILIKE ? THEN ").append(weight).append(" ELSE 0 END");
            params.add("%" + escapeLike(token) + "%");
        }
        sql.append(") AS kw_score FROM kb_vector WHERE 1=1 ");

        if (category != null && !category.isBlank()) {
            sql.append("AND metadata->>'category' = ? ");
            params.add(category.trim());
        }

        sql.append("ORDER BY kw_score DESC LIMIT ?");
        params.add(limit);

        List<KbChunkHitVO> raw = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> new KbChunkHitVO(
                        rs.getString("chunk_id"),
                        rs.getString("doc_code"),
                        rs.getString("title"),
                        rs.getString("category"),
                        rs.getString("breadcrumb"),
                        rs.getString("content"),
                        round4(rs.getDouble("kw_score")),
                        "KEYWORD"
                ),
                params.toArray()
        );
        return raw.stream().filter(item -> item.getScore() > 0.05).collect(Collectors.toList());
    }

    /**
     * 从查询语句中提取最多 10 个最具区分度的技术标识符与中文词项。
     */
    List<String> extractSearchTokens(String query) {
        Set<String> tokens = new LinkedHashSet<>();
        if (query == null || query.isBlank()) {
            return List.of();
        }
        Matcher idMatcher = IDENTIFIER_PATTERN.matcher(query);
        while (idMatcher.find() && tokens.size() < 8) {
            tokens.add(idMatcher.group());
        }

        Matcher cjkMatcher = CJK_SEQUENCE_PATTERN.matcher(query);
        while (cjkMatcher.find() && tokens.size() < 12) {
            String seq = cjkMatcher.group();
            if (seq.length() <= 4) {
                if (!CJK_STOP_WORDS.contains(seq)) {
                    tokens.add(seq);
                }
            } else {
                for (int i = 0; i <= seq.length() - 2 && tokens.size() < 12; i += 2) {
                    String bi = seq.substring(i, Math.min(i + 3, seq.length()));
                    if (!CJK_STOP_WORDS.contains(bi)) {
                        tokens.add(bi);
                    }
                }
            }
        }
        return new ArrayList<>(tokens);
    }

    private List<RagEvalCase> loadEvalCases() {
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource resource = resolver.getResource("classpath:knowledge/eval/rag_eval_cases.json");
            try (InputStream in = resource.getInputStream()) {
                return objectMapper.readValue(in, new TypeReference<List<RagEvalCase>>() {
                });
            }
        } catch (Exception ex) {
            throw new IllegalStateException("读取评测集 rag_eval_cases.json 失败", ex);
        }
    }

    private int findFirstDocRank(List<KbChunkHitVO> hits, String expectedDocCode) {
        for (int i = 0; i < hits.size(); i++) {
            if (expectedDocCode.equals(hits.get(i).getDocCode())) {
                return i + 1;
            }
        }
        return 0;
    }

    private boolean isAsciiIdentifier(String token) {
        for (int i = 0; i < token.length(); i++) {
            if (token.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    private String escapeLike(String token) {
        return token.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("计算 SHA-256 失败", ex);
        }
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private KbDocumentVO toDocumentVO(KbDocument entity) {
        return new KbDocumentVO(
                entity.getId(),
                entity.getDocCode(),
                entity.getTitle(),
                entity.getCategory(),
                entity.getChunkCount(),
                entity.getStatus(),
                entity.getIndexedAt()
        );
    }
}
