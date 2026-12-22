package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * RAG 20 题离线基准评测结果报告视图对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RagEvalReportVO {

    /** 评测题目总数 */
    private int totalCases;

    /** 评测 Top-K 窗口大小（默认 4） */
    private int topK;

    /** 纯向量检索总体 Hit@K（0.0 ~ 1.0） */
    private double vectorHitRate;

    /** 纯向量检索总体 MRR（0.0 ~ 1.0） */
    private double vectorMrr;

    /** RRF 混合检索总体 Hit@K（0.0 ~ 1.0） */
    private double hybridHitRate;

    /** RRF 混合检索总体 MRR（0.0 ~ 1.0） */
    private double hybridMrr;

    /** 专有名词类题目上纯向量 Hit@K */
    private double identifierVectorHitRate;

    /** 专有名词类题目上混合检索 Hit@K */
    private double identifierHybridHitRate;

    /** 未命中或双路排名存在显著差异的典型案例说明 */
    private List<String> caseHighlights;
}
