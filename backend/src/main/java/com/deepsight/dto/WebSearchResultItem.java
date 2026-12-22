package com.deepsight.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 外部联网搜索单条结果数据结构（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WebSearchResultItem {

    /** 网页标题 */
    private String title;

    /** 网页 URL */
    private String url;

    /** 网页摘要片段 */
    private String snippet;

    /** 相关性评分（0.0 ~ 1.0） */
    private double score;
}
