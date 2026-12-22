package com.deepsight.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 审校智能体（Critic）对当前已收集证据完备性的评估结果（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CritiqueResult {

    /** 当前证据是否足以支撑撰写高质量报告 */
    private boolean sufficient;

    /** 审校结论与缺口分析简述 */
    private String reason;

    /** 若存在缺口，需要补充检索的定向查询词列表（最多 2 条） */
    private List<String> supplementQueries = new ArrayList<>();
}
