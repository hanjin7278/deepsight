package com.deepsight.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * RAG 实验室检索对比请求入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KbSearchRequest {

    /** 检索问题文本 */
    @NotBlank(message = "检索问题不能为空")
    @Size(max = 200, message = "检索问题长度不能超过 200 字")
    private String query;

    /** 可选按文档分类过滤（如 AGENT_FRAMEWORK、RAG_PRACTICE） */
    private String category;

    /** 返回前 K 条结果，默认 4 */
    @Min(value = 1, message = "topK 最小为 1")
    @Max(value = 10, message = "topK 最大为 10")
    private Integer topK = 4;
}
