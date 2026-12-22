package com.deepsight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 基于已完成调研报告发起多轮追问的请求入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessageRequest {

    /** 追问问题文本 */
    @NotBlank(message = "追问内容不能为空")
    @Size(max = 500, message = "单次追问长度不能超过 500 字")
    private String question;
}
