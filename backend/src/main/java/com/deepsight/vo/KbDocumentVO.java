package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 私域知识库文档列表项视图对象（POJO，不含长正文以减小列表传输体积）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KbDocumentVO {

    /** 文档主键 ID */
    private Long id;

    /** 文档唯一业务编码 */
    private String docCode;

    /** 文档标题 */
    private String title;

    /** 文档分类 */
    private String category;

    /** 切片总数 */
    private Integer chunkCount;

    /** 状态：INDEXING / READY / FAILED */
    private String status;

    /** 最近一次向量化完成时间 */
    private OffsetDateTime indexedAt;
}
