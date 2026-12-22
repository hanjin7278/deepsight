package com.deepsight.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.entity.AgentTraceEvent;
import com.deepsight.entity.ResearchCitation;
import com.deepsight.entity.ResearchSession;
import com.deepsight.mapper.AgentTraceEventMapper;
import com.deepsight.mapper.ResearchCitationMapper;
import com.deepsight.vo.CitationVO;
import com.deepsight.vo.TraceEventVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 调研会话实时事件总线与轨迹持久化中枢：
 * 1) 将图节点状态流转、工具调用、审校反思持久化到 agent_trace_event 表；
 * 2) 向订阅了指定 sessionNo 的所有活跃 SseEmitter 推送结构化 SSE 事件；
 * 3) 支持断线重连或延迟订阅时的历史事件快照回放，消除前端发起请求与建立 EventSource 之间的竞态丢失。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SessionEventHub {

    /** 单条 SSE 长连接超时时间：10 分钟（覆盖人工确认大纲与流式撰稿全周期） */
    private static final long SSE_TIMEOUT_MS = 600_000L;

    private final AgentTraceEventMapper traceEventMapper;
    private final ResearchCitationMapper citationMapper;

    /** sessionNo -> 活跃 SSE 连接列表 */
    private final Map<String, CopyOnWriteArrayList<SseEmitter>> emittersBySession = new ConcurrentHashMap<>();

    /** sessionId -> 递增事件序号生成器 */
    private final Map<Long, AtomicInteger> seqGenerators = new ConcurrentHashMap<>();

    /**
     * 注册一个新的 SSE 订阅者，并立即回放该会话已产生的轨迹事件、引用池与当前状态快照。
     */
    public SseEmitter subscribe(ResearchSession session) {
        String sessionNo = session.getSessionNo();
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list = emittersBySession.computeIfAbsent(
                sessionNo, k -> new CopyOnWriteArrayList<>()
        );
        list.add(emitter);

        Runnable cleanup = () -> removeEmitter(sessionNo, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        // 立即回放已落库的历史事件、大纲、引用池及状态，确保页面刷新或异步竞态不丢任何一帧
        replaySnapshot(session, emitter);

        if ("COMPLETED".equals(session.getStatus()) || "FAILED".equals(session.getStatus())) {
            safeComplete(sessionNo, emitter);
        }
        return emitter;
    }

    /**
     * 记录一条智能体轨迹事件到数据库并实时广播给所有订阅该会话的客户端。
     */
    public TraceEventVO recordAndPublishTrace(
            Long sessionId,
            String sessionNo,
            String nodeName,
            String eventType,
            Map<String, Object> payload,
            int tokens,
            long durationMs) {
        AtomicInteger seqGen = seqGenerators.computeIfAbsent(sessionId, this::initSeqFromDb);
        int seqNo = seqGen.incrementAndGet();
        OffsetDateTime now = OffsetDateTime.now();

        AgentTraceEvent entity = new AgentTraceEvent();
        entity.setSessionId(sessionId);
        entity.setSeqNo(seqNo);
        entity.setNodeName(nodeName);
        entity.setEventType(eventType);
        entity.setPayloadJson(payload == null ? Map.of() : payload);
        entity.setTokens(tokens);
        entity.setDurationMs(durationMs);
        entity.setCreatedAt(now);
        traceEventMapper.insert(entity);

        TraceEventVO vo = new TraceEventVO(
                seqNo, nodeName, eventType, entity.getPayloadJson(), tokens, durationMs, now
        );
        broadcast(sessionNo, "node_event", vo);
        return vo;
    }

    /**
     * 广播研究大纲已就绪事件（进入人工确认 HITL 状态时触发）。
     */
    public void publishPlanReady(String sessionNo, Object plan) {
        broadcast(sessionNo, "plan_ready", plan);
    }

    /**
     * 广播新增一条编号引用来源（供前端右侧来源池实时展示）。
     */
    public void publishCitationAdded(String sessionNo, CitationVO citation) {
        broadcast(sessionNo, "citation_added", citation);
    }

    /**
     * 广播撰稿智能体流式生成的增量 Markdown 文本块。
     */
    public void publishReportDelta(String sessionNo, String deltaText) {
        if (deltaText == null || deltaText.isEmpty()) {
            return;
        }
        broadcast(sessionNo, "report_delta", Map.of("delta", deltaText));
    }

    /**
     * 广播会话状态变更事件；若进入终态（COMPLETED / FAILED），自动优雅关闭连接并释放内存状态。
     */
    public void publishStatus(Long sessionId, String sessionNo, String status, String message) {
        broadcast(sessionNo, "session_status", Map.of(
                "sessionNo", sessionNo,
                "status", status,
                "message", message == null ? "" : message
        ));
        if ("COMPLETED".equals(status) || "FAILED".equals(status)) {
            completeAll(sessionNo);
            if (sessionId != null) {
                seqGenerators.remove(sessionId);
            }
        }
    }

    private void replaySnapshot(ResearchSession session, SseEmitter emitter) {
        try {
            List<AgentTraceEvent> traces = traceEventMapper.selectList(
                    new LambdaQueryWrapper<AgentTraceEvent>()
                            .eq(AgentTraceEvent::getSessionId, session.getId())
                            .orderByAsc(AgentTraceEvent::getSeqNo)
            );
            for (AgentTraceEvent t : traces) {
                TraceEventVO vo = new TraceEventVO(
                        t.getSeqNo(), t.getNodeName(), t.getEventType(),
                        t.getPayloadJson(), t.getTokens(), t.getDurationMs(), t.getCreatedAt()
                );
                emitter.send(SseEmitter.event().name("node_event").data(vo));
            }

            if (session.getPlanJson() != null) {
                emitter.send(SseEmitter.event().name("plan_ready").data(session.getPlanJson()));
            }

            List<ResearchCitation> citations = citationMapper.selectList(
                    new LambdaQueryWrapper<ResearchCitation>()
                            .eq(ResearchCitation::getSessionId, session.getId())
                            .orderByAsc(ResearchCitation::getCiteIndex)
            );
            for (ResearchCitation c : citations) {
                CitationVO cvo = new CitationVO(
                        c.getCiteIndex(), c.getSourceType(), c.getTitle(),
                        c.getUrlOrDoc(), c.getSection(), c.getSnippet(),
                        c.getScore() == null ? null : c.getScore().doubleValue()
                );
                emitter.send(SseEmitter.event().name("citation_added").data(cvo));
            }

            if (session.getReportMd() != null && !session.getReportMd().isBlank()) {
                emitter.send(SseEmitter.event().name("report_snapshot").data(Map.of("reportMd", session.getReportMd())));
            }

            emitter.send(SseEmitter.event().name("session_status").data(Map.of(
                    "sessionNo", session.getSessionNo(),
                    "status", session.getStatus(),
                    "message", session.getErrorMessage() == null ? "" : session.getErrorMessage()
            )));
        } catch (IOException ex) {
            removeEmitter(session.getSessionNo(), emitter);
        }
    }

    private void broadcast(String sessionNo, String eventName, Object data) {
        CopyOnWriteArrayList<SseEmitter> list = emittersBySession.get(sessionNo);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(data));
            } catch (Exception ex) {
                removeEmitter(sessionNo, emitter);
            }
        }
    }

    private void completeAll(String sessionNo) {
        CopyOnWriteArrayList<SseEmitter> list = emittersBySession.remove(sessionNo);
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        }
    }

    private void safeComplete(String sessionNo, SseEmitter emitter) {
        removeEmitter(sessionNo, emitter);
        try {
            emitter.complete();
        } catch (Exception ignored) {
        }
    }

    private void removeEmitter(String sessionNo, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersBySession.get(sessionNo);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emittersBySession.remove(sessionNo, list);
            }
        }
    }

    private AtomicInteger initSeqFromDb(Long sessionId) {
        List<AgentTraceEvent> latest = traceEventMapper.selectList(
                new LambdaQueryWrapper<AgentTraceEvent>()
                        .eq(AgentTraceEvent::getSessionId, sessionId)
                        .orderByDesc(AgentTraceEvent::getSeqNo)
                        .last("LIMIT 1")
        );
        int maxSeq = latest.isEmpty() || latest.get(0).getSeqNo() == null ? 0 : latest.get(0).getSeqNo();
        return new AtomicInteger(maxSeq);
    }
}
