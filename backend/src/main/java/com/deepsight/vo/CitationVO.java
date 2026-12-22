package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 调研报告引用来源视图对象（对应报告正文角标 [1..N]，POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CitationVO {

    /** 会话内递增引用编号（1, 2, 3...） */
    private Integer citeIndex;

    /** 来源类型：WEB 外部网页；KB 私域知识库切片 */
    private String sourceType;

    /** 网页标题或知识库文档标题 */
    private String title;

    /** 外部网页 URL 或私域知识库 doc_code */
    private String urlOrDoc;

    /** 知识库章节面包屑路径，外部网页可为空 */
    private String section;

    /** 命中的核心正文摘录片段 */
    private String snippet;

    /** 相关性得分 */
    private Double score;
}
