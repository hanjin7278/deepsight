package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 私域知识库文档实体类，对应数据库表 kb_document。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("kb_document")
public class KbDocument {

    /** 文档自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 文档唯一业务编码 */
    private String docCode;

    /** 文档标题 */
    private String title;

    /** 文档分类（如 AGENT_FRAMEWORK、RAG_PRACTICE、MCP_SPEC、AI_SECURITY、HIGH_CONCURRENCY） */
    private String category;

    /** 预置文档的类路径相对位置，管理端上传时可为空 */
    private String sourcePath;

    /** Markdown 原文内容 */
    private String contentMd;

    /** 原文 SHA-256 哈希摘要，用于增量判断文档是否发生变更 */
    private String contentHash;

    /** 切分并写入 kb_vector 的切片数量 */
    private Integer chunkCount;

    /** 索引状态：INDEXING / READY / FAILED */
    private String status;

    /** 最近一次完成向量化入库的时间 */
    private OffsetDateTime indexedAt;

    /** 创建时间 */
    private OffsetDateTime createdAt;

    /** 最后更新时间 */
    private OffsetDateTime updatedAt;
}
