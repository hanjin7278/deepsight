package com.deepsight.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.deepsight.common.BizException;
import com.deepsight.common.ErrorCode;
import com.deepsight.config.QuotaProperties;
import com.deepsight.dto.ApprovePlanRequest;
import com.deepsight.dto.ChatMessageRequest;
import com.deepsight.dto.CreateSessionRequest;
import com.deepsight.dto.ResearchPlan;
import com.deepsight.dto.SubQuestionItem;
import com.deepsight.entity.AgentTraceEvent;
import com.deepsight.entity.ResearchMessage;
import com.deepsight.entity.ResearchSession;
import com.deepsight.mapper.AgentTraceEventMapper;
import com.deepsight.mapper.ResearchMessageMapper;
import com.deepsight.mapper.ResearchSessionMapper;
import com.deepsight.vo.CitationVO;
import com.deepsight.vo.ResearchMessageVO;
import com.deepsight.vo.SessionDetailVO;
import com.deepsight.vo.SessionSummaryVO;
import com.deepsight.vo.TraceEventVO;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 深度调研会话全生命周期业务服务：
 * 串联 Redis Lua 配额预留、异步图编排启动、HITL 大纲审批恢复、SSE 实时流订阅及报告上下文多轮追问。
 */
@Service
public class ResearchSessionService {

    /** 系统预置精选案例会话固定归属 userId = 0，所有登录访客均可免配额回放浏览 */
    public static final long PRESET_SHOWCASE_USER_ID = 0L;

    private static final Pattern CITATION_TAG_PATTERN = Pattern.compile("\\[(\\d{1,3})\\]");

    private final ResearchSessionMapper sessionMapper;
    private final AgentTraceEventMapper traceEventMapper;
    private final ResearchMessageMapper messageMapper;
    private final CitationPoolService citationPoolService;
    private final DeepSightGraphService graphService;
    private final SessionEventHub eventHub;
    private final QuotaService quotaService;
    private final QuotaProperties quotaProperties;
    private final ChatModel chatModel;
    private final Executor graphExecutor;

    public ResearchSessionService(
            ResearchSessionMapper sessionMapper,
            AgentTraceEventMapper traceEventMapper,
            ResearchMessageMapper messageMapper,
            CitationPoolService citationPoolService,
            DeepSightGraphService graphService,
            SessionEventHub eventHub,
            QuotaService quotaService,
            QuotaProperties quotaProperties,
            ChatModel chatModel,
            @Qualifier("researchGraphExecutor") Executor graphExecutor) {
        this.sessionMapper = sessionMapper;
        this.traceEventMapper = traceEventMapper;
        this.messageMapper = messageMapper;
        this.citationPoolService = citationPoolService;
        this.graphService = graphService;
        this.eventHub = eventHub;
        this.quotaService = quotaService;
        this.quotaProperties = quotaProperties;
        this.chatModel = chatModel;
        this.graphExecutor = graphExecutor;
    }

    /**
     * 创建新的深度调研会话：先通过 Redis Lua 原子预留账号与 IP 配额，再异步投递 StateGraph 规划阶段。
     */
    public SessionSummaryVO createSession(Long userId, String clientIp, CreateSessionRequest request) {
        List<String> modes = normalizeSearchModes(request.getSearchModes());
        quotaService.checkAndReserveSessionQuota(userId, clientIp);

        OffsetDateTime now = OffsetDateTime.now();
        String sessionNo = "ds_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        ResearchSession entity = new ResearchSession();
        entity.setSessionNo(sessionNo);
        entity.setUserId(userId);
        entity.setClientIp(clientIp);
        entity.setTopic(request.getTopic().trim());
        entity.setSearchModes(modes);
        entity.setStatus("PLANNING");
        entity.setReflectionCount(0);
        entity.setModelCallCount(0);
        entity.setTotalTokens(0L);
        entity.setDurationMs(0L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        sessionMapper.insert(entity);

        graphExecutor.execute(() -> graphService.runPlanningPhase(entity));
        return toSummaryVO(entity);
    }

    /**
     * 用户确认或修改研究大纲后，使用数据库 CAS 状态锁防止重复点击，随后异步恢复 StateGraph 执行。
     */
    public SessionSummaryVO approvePlanAndResume(
            Long userId, boolean isAdmin, String sessionNo, ApprovePlanRequest request) {
        ResearchSession session = requireAccessibleSession(userId, isAdmin, sessionNo, true);
        ResearchPlan approvedPlan = sanitizeApprovedPlan(request.getPlan(), session.getSearchModes());

        // CAS 更新状态：仅当 status 仍为 WAITING_APPROVAL 时才允许推进到 RESEARCHING，杜绝并发双击重入
        int updated = sessionMapper.update(
                null,
                new LambdaUpdateWrapper<ResearchSession>()
                        .eq(ResearchSession::getId, session.getId())
                        .eq(ResearchSession::getStatus, "WAITING_APPROVAL")
                        .set(ResearchSession::getStatus, "RESEARCHING")
                        .set(ResearchSession::getUpdatedAt, OffsetDateTime.now())
        );
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "当前会话不处于待确认大纲状态或已被提交执行");
        }

        session.setPlanJson(approvedPlan);
        session.setStatus("RESEARCHING");
        graphExecutor.execute(() -> graphService.resumeFromApprovedPlan(session, approvedPlan));
        return toSummaryVO(session);
    }

    /**
     * 建立指定调研会话的 SSE 实时事件流订阅（支持断线重连与历史快照回放）。
     */
    public SseEmitter subscribeStream(Long userId, boolean isAdmin, String sessionNo) {
        ResearchSession session = requireAccessibleSession(userId, isAdmin, sessionNo, false);
        return eventHub.subscribe(session);
    }

    /**
     * 查询当前用户可见的会话列表（包含系统预置精选案例 + 当前用户发起的历史会话）。
     */
    public List<SessionSummaryVO> listSessions(Long userId) {
        List<ResearchSession> list = sessionMapper.selectList(
                new LambdaQueryWrapper<ResearchSession>()
                        .in(ResearchSession::getUserId, List.of(PRESET_SHOWCASE_USER_ID, userId))
                        .orderByDesc(ResearchSession::getCreatedAt)
                        .last("LIMIT 50")
        );
        return list.stream().map(this::toSummaryVO).collect(Collectors.toList());
    }

    /**
     * 查询单次调研会话完整详情（含大纲、报告 Markdown、编号引用池、轨迹时间轴与追问历史）。
     */
    public SessionDetailVO getSessionDetail(Long userId, boolean isAdmin, String sessionNo) {
        ResearchSession session = requireAccessibleSession(userId, isAdmin, sessionNo, false);
        List<CitationVO> citations = citationPoolService.listBySessionId(session.getId());

        List<AgentTraceEvent> traces = traceEventMapper.selectList(
                new LambdaQueryWrapper<AgentTraceEvent>()
                        .eq(AgentTraceEvent::getSessionId, session.getId())
                        .orderByAsc(AgentTraceEvent::getSeqNo)
        );
        List<TraceEventVO> traceVOs = traces.stream()
                .map(t -> new TraceEventVO(
                        t.getSeqNo(), t.getNodeName(), t.getEventType(),
                        t.getPayloadJson(), t.getTokens(), t.getDurationMs(), t.getCreatedAt()
                ))
                .collect(Collectors.toList());

        List<ResearchMessage> messages = messageMapper.selectList(
                new LambdaQueryWrapper<ResearchMessage>()
                        .eq(ResearchMessage::getSessionId, session.getId())
                        .orderByAsc(ResearchMessage::getId)
        );
        List<ResearchMessageVO> msgVOs = messages.stream().map(this::toMessageVO).collect(Collectors.toList());

        return new SessionDetailVO(
                session.getSessionNo(),
                session.getTopic(),
                session.getSearchModes(),
                session.getPlanJson(),
                session.getStatus(),
                PRESET_SHOWCASE_USER_ID == session.getUserId(),
                session.getReflectionCount(),
                session.getReportMd(),
                session.getErrorMessage(),
                session.getModelCallCount(),
                session.getTotalTokens(),
                session.getDurationMs(),
                session.getCreatedAt(),
                citations,
                traceVOs,
                msgVOs
        );
    }

    /**
     * 基于已完成的研究报告与编号引用证据池进行多轮深度追问（消耗 CHAT 配额）。
     */
    public ResearchMessageVO askFollowUp(
            Long userId, boolean isAdmin, String clientIp, String sessionNo, ChatMessageRequest request) {
        ResearchSession session = requireAccessibleSession(userId, isAdmin, sessionNo, false);
        if (!"COMPLETED".equals(session.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "仅已完成的调研报告支持发起追问");
        }

        quotaService.checkAndReserveChatQuota(userId, clientIp);

        List<CitationVO> citations = citationPoolService.listBySessionId(session.getId());
        String poolBlock = citationPoolService.formatPoolForPrompt(citations);

        List<ResearchMessage> history = messageMapper.selectList(
                new LambdaQueryWrapper<ResearchMessage>()
                        .eq(ResearchMessage::getSessionId, session.getId())
                        .orderByDesc(ResearchMessage::getId)
                        .last("LIMIT 6")
        );

        String question = request.getQuestion().trim();
        OffsetDateTime userTime = OffsetDateTime.now();
        ResearchMessage userMsg = new ResearchMessage(
                null, session.getId(), "USER", question, List.of(), 0, userTime
        );
        messageMapper.insert(userMsg);

        String sys = """
                你是 DeepSight 报告解读顾问。请严格基于当前调研报告正文与 <reference_data> 编号证据池回答用户追问。
                规则：
                1. 引用证据池事实时请标注对应的 [n] 数字角标（范围 1..%d），严禁编造不存在的编号或外部链接；
                2. 若报告与证据池未涉及该细节，请坦诚说明当前调研未覆盖该范围并给出合理建议；
                3. 回答简明扼要、重点突出。
                """.formatted(Math.max(1, citations.size()));

        List<Message> promptMessages = new ArrayList<>();
        promptMessages.add(new SystemMessage(sys + "\n\n【当前报告正文】\n"
                + (session.getReportMd() == null ? "" : session.getReportMd())
                + "\n\n【编号证据池】\n" + poolBlock));

        for (int i = history.size() - 1; i >= 0; i--) {
            ResearchMessage h = history.get(i);
            if ("USER".equals(h.getRole())) {
                promptMessages.add(new UserMessage(h.getContent()));
            } else {
                promptMessages.add(new AssistantMessage(h.getContent()));
            }
        }
        promptMessages.add(new UserMessage(question));

        SessionMeteredChatModel meter = new SessionMeteredChatModel(
                chatModel, userId, clientIp, quotaProperties.getChatModelCallCap(), quotaService, 0, 0L
        );
        ChatResponse resp = meter.call(new Prompt(promptMessages));
        String answer = resp.getResult() != null && resp.getResult().getOutput() != null
                ? resp.getResult().getOutput().getText() : "未能生成有效回答。";

        List<Integer> citedIndices = extractCitedIndices(answer, citations.size());
        int usedTokens = (int) meter.getTotalTokens();

        ResearchMessage assistantMsg = new ResearchMessage(
                null, session.getId(), "ASSISTANT", answer, citedIndices, usedTokens, OffsetDateTime.now()
        );
        messageMapper.insert(assistantMsg);
        return toMessageVO(assistantMsg);
    }

    private ResearchSession requireAccessibleSession(
            Long userId, boolean isAdmin, String sessionNo, boolean writeOperation) {
        ResearchSession session = sessionMapper.selectOne(
                new LambdaQueryWrapper<ResearchSession>().eq(ResearchSession::getSessionNo, sessionNo)
        );
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "调研会话不存在: " + sessionNo);
        }
        boolean isOwner = userId != null && userId.equals(session.getUserId());
        boolean isPreset = PRESET_SHOWCASE_USER_ID == session.getUserId();
        if (writeOperation) {
            if (!isOwner && !isAdmin) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权修改他人或系统预置的调研会话");
            }
        } else {
            if (!isOwner && !isPreset && !isAdmin) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权访问该调研会话");
            }
        }
        return session;
    }

    private List<String> normalizeSearchModes(List<String> rawModes) {
        if (rawModes == null || rawModes.isEmpty()) {
            return List.of("WEB", "KB");
        }
        Set<String> valid = new LinkedHashSet<>();
        for (String m : rawModes) {
            if (m == null) {
                continue;
            }
            String upper = m.trim().toUpperCase();
            if ("WEB".equals(upper) || "KB".equals(upper)) {
                valid.add(upper);
            }
        }
        if (valid.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "至少需要启用一种有效检索源（WEB 或 KB）");
        }
        return new ArrayList<>(valid);
    }

    private ResearchPlan sanitizeApprovedPlan(ResearchPlan plan, List<String> allowedModes) {
        if (plan == null || plan.getSubQuestions() == null || plan.getSubQuestions().isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "研究大纲至少需包含 1 个子问题");
        }
        List<SubQuestionItem> enabledList = new ArrayList<>();
        int seq = 1;
        String defaultMode = allowedModes.contains("KB") ? "KB" : "WEB";
        for (SubQuestionItem q : plan.getSubQuestions()) {
            if (q != null && Boolean.TRUE.equals(q.getEnabled()) && q.getQuestion() != null && !q.getQuestion().isBlank()) {
                String src = q.getSearchHint() == null ? defaultMode : q.getSearchHint().trim().toUpperCase();
                if (!allowedModes.contains(src)) {
                    src = defaultMode;
                }
                enabledList.add(new SubQuestionItem(seq++, q.getQuestion().trim(), src, true));
                if (enabledList.size() >= 6) {
                    break;
                }
            }
        }
        if (enabledList.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少保留 1 个启用状态的子问题后再开始调研");
        }
        String obj = (plan.getObjective() == null || plan.getObjective().isBlank())
                ? "围绕核心课题展开多源验证与结构化综述"
                : plan.getObjective().trim();
        return new ResearchPlan(obj, enabledList);
    }

    private List<Integer> extractCitedIndices(String text, int maxCite) {
        if (text == null || maxCite <= 0) {
            return List.of();
        }
        Set<Integer> found = new LinkedHashSet<>();
        Matcher m = CITATION_TAG_PATTERN.matcher(text);
        while (m.find()) {
            int idx = Integer.parseInt(m.group(1));
            if (idx >= 1 && idx <= maxCite) {
                found.add(idx);
            }
        }
        return new ArrayList<>(found);
    }

    private SessionSummaryVO toSummaryVO(ResearchSession s) {
        return new SessionSummaryVO(
                s.getSessionNo(),
                s.getTopic(),
                s.getSearchModes(),
                s.getStatus(),
                PRESET_SHOWCASE_USER_ID == s.getUserId(),
                s.getModelCallCount(),
                s.getTotalTokens(),
                s.getDurationMs(),
                s.getCreatedAt()
        );
    }

    private ResearchMessageVO toMessageVO(ResearchMessage m) {
        return new ResearchMessageVO(
                m.getId(),
                m.getRole(),
                m.getContent(),
                m.getCitationsJson() == null ? List.of() : m.getCitationsJson(),
                m.getTokens(),
                m.getCreatedAt()
        );
    }
}
