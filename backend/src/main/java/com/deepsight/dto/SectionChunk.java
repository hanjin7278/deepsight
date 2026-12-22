package com.deepsight.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Markdown 按章节结构化切分后的单个切片对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SectionChunk {

    /** 文档内递增切片序号（从 1 开始） */
    private int chunkIndex;

    /** 章节面包屑路径，如“企业级 Agentic RAG 落地实践 > RRF 重排算法” */
    private String breadcrumb;

    /** 带有章节上下文标题前缀的切片文本内容 */
    private String content;
}
