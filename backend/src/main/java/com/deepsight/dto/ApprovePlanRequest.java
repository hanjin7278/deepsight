package com.deepsight.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户在前端确认或修改研究大纲后恢复图执行的请求入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovePlanRequest {

    /** 用户确认或编辑后的研究大纲 */
    @NotNull(message = "确认后的研究大纲不能为空")
    @Valid
    private ResearchPlan plan;
}
