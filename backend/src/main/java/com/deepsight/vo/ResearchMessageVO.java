package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 调研报告多轮追问单条消息视图对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResearchMessageVO {

    /** 消息主键 ID */
    private Long id;

    /** 消息角色：USER / ASSISTANT */
    private String role;

    /** 消息正文内容 */
    private String content;

    /** 引用的角标编号列表 */
    private List<Integer> citations;

    /** 消耗 Token 数 */
    private Integer tokens;

    /** 创建时间 */
    private OffsetDateTime createdAt;
}
