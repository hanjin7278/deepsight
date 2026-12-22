package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 调研引用来源池实体类，对应数据库表 research_citation。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("research_citation")
public class ResearchCitation {

    /** 引用自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属调研会话 ID，关联 research_session.id */
    private Long sessionId;

    /** 会话内递增引用编号（对应报告中的 [1]、[2] 角标） */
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

    /** 检索相关性或融合排序得分 */
    private BigDecimal score;

    /** 记录创建时间 */
    private OffsetDateTime createdAt;
}
