package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 知识库检索命中的单个切片视图对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KbChunkHitVO {

    /** 切片 UUID */
    private String chunkId;

    /** 所属文档编码 */
    private String docCode;

    /** 所属文档标题 */
    private String title;

    /** 文档分类 */
    private String category;

    /** 章节面包屑路径 */
    private String breadcrumb;

    /** 切片正文内容 */
    private String content;

    /** 相似度或 RRF 融合得分 */
    private double score;

    /** 召回通道标识：VECTOR（仅向量）/ KEYWORD（仅关键词）/ BOTH（双路同时命中） */
    private String matchChannel;
}
