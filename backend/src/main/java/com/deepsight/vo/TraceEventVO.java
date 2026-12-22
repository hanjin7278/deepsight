package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 智能体图节点执行轨迹事件视图对象（供前端拓扑与事件时间轴渲染，POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TraceEventVO {

    /** 会话内递增事件序号 */
    private Integer seqNo;

    /** 图节点或智能体名称 */
    private String nodeName;

    /** 事件类型：NODE_START / NODE_END / TOOL_CALL / HITL_PAUSE / CRITIQUE_RETRY / ERROR */
    private String eventType;

    /** 事件结构化详情 */
    private Map<String, Object> payload;

    /** 消耗 Token 数 */
    private Integer tokens;

    /** 耗时（毫秒） */
    private Long durationMs;

    /** 事件发生时间 */
    private OffsetDateTime createdAt;
}
