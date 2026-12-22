package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * RAG 实验室检索对比结果视图对象：同屏对比纯向量检索与 RRF 混合检索效果（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KbSearchCompareVO {

    /** 原始查询词 */
    private String query;

    /** 纯向量检索命中列表 */
    private List<KbChunkHitVO> vectorHits;

    /** 纯向量检索耗时（毫秒） */
    private long vectorLatencyMs;

    /** 向量 + 全文 RRF 混合检索命中列表 */
    private List<KbChunkHitVO> hybridHits;

    /** RRF 混合检索耗时（毫秒） */
    private long hybridLatencyMs;
}
