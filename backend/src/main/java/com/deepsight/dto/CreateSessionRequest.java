package com.deepsight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 发起一次深度调研会话的请求入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateSessionRequest {

    /** 用户输入的调研课题 */
    @NotBlank(message = "调研课题不能为空")
    @Size(min = 4, max = 300, message = "调研课题长度需在 4~300 字之间")
    private String topic;

    /** 启用的检索通道列表，可选值 WEB（全网搜索）、KB（私域知识库），默认全开 */
    private List<String> searchModes;
}
