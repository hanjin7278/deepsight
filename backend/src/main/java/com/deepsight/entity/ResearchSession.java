package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.deepsight.common.ResearchPlanJsonbTypeHandler;
import com.deepsight.common.StringListJsonbTypeHandler;
import com.deepsight.dto.ResearchPlan;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 深度调研会话实体类，对应数据库表 research_session。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName(value = "research_session", autoResultMap = true)
public class ResearchSession {

    /** 会话自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对外会话编号（同时作为 StateGraph Checkpoint 的 threadId） */
    private String sessionNo;

    /** 发起调研的用户 ID，关联 sys_user.id */
    private Long userId;

    /** 发起调研时的客户端真实 IP */
    private String clientIp;

    /** 用户输入的调研课题 */
    private String topic;

    /** 启用的检索源列表 JSONB（WEB / KB） */
    @TableField(typeHandler = StringListJsonbTypeHandler.class)
    private List<String> searchModes;

    /** 研究大纲 JSONB */
    @TableField(typeHandler = ResearchPlanJsonbTypeHandler.class)
    private ResearchPlan planJson;

    /** 会话状态：PLANNING / WAITING_APPROVAL / RESEARCHING / WRITING / COMPLETED / FAILED */
    private String status;

    /** 审校节点触发补充检索的反思轮数 */
    private Integer reflectionCount;

    /** 最终生成的带 [n] 引用角标的 Markdown 研究报告 */
    private String reportMd;

    /** 执行失败时的简要错误原因 */
    private String errorMessage;

    /** 本次调研累计调用大模型的次数 */
    private Integer modelCallCount;

    /** 本次调研累计消耗的 Token 总数 */
    private Long totalTokens;

    /** 本次调研端到端执行耗时（毫秒） */
    private Long durationMs;

    /** 会话创建时间 */
    private OffsetDateTime createdAt;

    /** 会话最后更新时间 */
    private OffsetDateTime updatedAt;
}
