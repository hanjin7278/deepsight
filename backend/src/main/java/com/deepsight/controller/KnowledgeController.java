package com.deepsight.controller;

import com.deepsight.common.Result;
import com.deepsight.dto.KbSearchRequest;
import com.deepsight.dto.UploadDocumentRequest;
import com.deepsight.service.KnowledgeService;
import com.deepsight.vo.KbChunkHitVO;
import com.deepsight.vo.KbDocumentVO;
import com.deepsight.vo.KbSearchCompareVO;
import com.deepsight.vo.RagEvalReportVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 私域知识库管理、RAG 检索对比实验室及离线基准评测接口。
 */
@RestController
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    /**
     * 获取私域知识库文档列表（登录态可见）。
     */
    @GetMapping("/api/kb/documents")
    public Result<List<KbDocumentVO>> listDocuments() {
        return Result.ok(knowledgeService.listDocuments());
    }

    /**
     * 查看单篇知识文档的所有章节切片与面包屑预览（登录态可见）。
     */
    @GetMapping("/api/kb/documents/{docCode}/chunks")
    public Result<List<KbChunkHitVO>> listDocumentChunks(@PathVariable String docCode) {
        return Result.ok(knowledgeService.listDocumentChunks(docCode));
    }

    /**
     * RAG 检索实验室：同屏返回纯向量检索与双路 RRF 混合检索命中结果及耗时（登录态可见）。
     */
    @PostMapping("/api/kb/search")
    public Result<KbSearchCompareVO> compareSearch(@Valid @RequestBody KbSearchRequest request) {
        return Result.ok(knowledgeService.compareSearch(request));
    }

    /**
     * 管理员上传新增或覆盖更新 Markdown 知识文档并立即重建向量切片（仅 ADMIN 可调用）。
     */
    @PostMapping("/api/admin/kb/documents")
    public Result<KbDocumentVO> uploadDocument(@Valid @RequestBody UploadDocumentRequest request) {
        return Result.ok(knowledgeService.uploadAndIndex(request));
    }

    /**
     * 管理员一键运行预置 20 题 RAG 基准评测集（仅 ADMIN 可调用）。
     */
    @PostMapping("/api/admin/kb/evaluate")
    public Result<RagEvalReportVO> evaluateBenchmark(
            @RequestParam(name = "topK", defaultValue = "4") int topK) {
        return Result.ok(knowledgeService.runBenchmarkEvaluation(topK));
    }
}
