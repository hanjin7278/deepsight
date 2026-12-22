package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 左侧边栏历史调研会话列表项视图对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SessionSummaryVO {

    /** 对外会话唯一编号 */
    private String sessionNo;

    /** 调研课题标题 */
    private String topic;

    /** 启用的检索源列表（WEB / KB） */
    private List<String> searchModes;

    /** 会话状态：PLANNING / WAITING_APPROVAL / RESEARCHING / WRITING / COMPLETED / FAILED */
    private String status;

    /** 是否为系统预置精选回放案例（不消耗配额） */
    private boolean preset;

    /** 累计大模型调用次数 */
    private Integer modelCallCount;

    /** 累计消耗 Token 数 */
    private Long totalTokens;

    /** 端到端执行耗时（毫秒） */
    private Long durationMs;

    /** 创建时间 */
    private OffsetDateTime createdAt;
}
