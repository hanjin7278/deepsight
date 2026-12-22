package com.deepsight.vo;

import com.deepsight.dto.ResearchPlan;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 深度调研会话完整详情视图对象（包含大纲、报告、编号引用池、执行轨迹与追问记录，POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SessionDetailVO {

    /** 对外会话唯一编号 */
    private String sessionNo;

    /** 调研课题标题 */
    private String topic;

    /** 启用的检索源列表 */
    private List<String> searchModes;

    /** 研究大纲 */
    private ResearchPlan plan;

    /** 会话状态 */
    private String status;

    /** 是否为系统预置精选回放案例 */
    private boolean preset;

    /** 审校触发补充检索的反思轮数 */
    private Integer reflectionCount;

    /** 最终生成的带 [n] 引用角标的 Markdown 研究报告 */
    private String reportMd;

    /** 失败原因（仅 FAILED 状态非空） */
    private String errorMessage;

    /** 累计大模型调用次数 */
    private Integer modelCallCount;

    /** 累计消耗 Token 总数 */
    private Long totalTokens;

    /** 端到端执行耗时（毫秒） */
    private Long durationMs;

    /** 创建时间 */
    private OffsetDateTime createdAt;

    /** 编号引用来源池 [1..N] */
    private List<CitationVO> citations;

    /** 智能体图节点执行轨迹列表 */
    private List<TraceEventVO> traceEvents;

    /** 报告完成后的追问对话列表 */
    private List<ResearchMessageVO> messages;
}
