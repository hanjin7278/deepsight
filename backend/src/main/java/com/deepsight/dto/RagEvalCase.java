package com.deepsight.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * RAG 离线基准评测单题数据结构（对应 rag_eval_cases.json，POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RagEvalCase {

    /** 题目编号，如 Q01 */
    private String id;

    /** 评测问题文本 */
    private String question;

    /** 期望命中的标准文档编码 */
    private String expectedDocCode;

    /** 题目子类别：SEMANTIC 语义理解类；IDENTIFIER 专有名词/类名配置类 */
    private String category;
}
