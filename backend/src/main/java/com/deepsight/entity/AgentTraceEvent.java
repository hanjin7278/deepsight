package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.deepsight.common.StringObjectMapJsonbTypeHandler;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 智能体执行轨迹事件实体类，对应数据库表 agent_trace_event。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName(value = "agent_trace_event", autoResultMap = true)
public class AgentTraceEvent {

    /** 事件自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属调研会话 ID，关联 research_session.id */
    private Long sessionId;

    /** 会话内递增事件序号 */
    private Integer seqNo;

    /** 触发事件的图节点或智能体名称 */
    private String nodeName;

    /** 事件类型：NODE_START / NODE_END / TOOL_CALL / HITL_PAUSE / CRITIQUE_RETRY / ERROR */
    private String eventType;

    /** 事件详情 JSONB */
    @TableField(typeHandler = StringObjectMapJsonbTypeHandler.class)
    private Map<String, Object> payloadJson;

    /** 该步骤消耗的大模型 Token 数 */
    private Integer tokens;

    /** 该步骤执行耗时（毫秒） */
    private Long durationMs;

    /** 事件记录时间 */
    private OffsetDateTime createdAt;
}
