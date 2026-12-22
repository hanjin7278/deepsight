package com.deepsight.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.deepsight.common.IpUtils;
import com.deepsight.common.Result;
import com.deepsight.config.QuotaProperties;
import com.deepsight.dto.ApprovePlanRequest;
import com.deepsight.dto.ChatMessageRequest;
import com.deepsight.dto.CreateSessionRequest;
import com.deepsight.service.ResearchSessionService;
import com.deepsight.vo.ResearchMessageVO;
import com.deepsight.vo.SessionDetailVO;
import com.deepsight.vo.SessionSummaryVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 深度调研会话核心控制器：
 * 提供发起调研、SSE 实时轨迹与报告流订阅、HITL 大纲确认恢复、会话列表/详情查询及报告多轮追问接口。
 */
@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class ResearchSessionController {

    private final ResearchSessionService sessionService;
    private final QuotaProperties quotaProperties;

    /**
     * 发起新的多智能体深度调研会话。
     */
    @PostMapping
    public Result<SessionSummaryVO> createSession(
            @Valid @RequestBody CreateSessionRequest request,
            HttpServletRequest httpRequest) {
        Long userId = StpUtil.getLoginIdAsLong();
        String clientIp = IpUtils.extractClientIp(httpRequest, quotaProperties.getTrustedProxies());
        return Result.ok(sessionService.createSession(userId, clientIp, request));
    }

    /**
     * 获取当前用户可见的历史调研会话与精选预置案例列表。
     */
    @GetMapping
    public Result<List<SessionSummaryVO>> listSessions() {
        Long userId = StpUtil.getLoginIdAsLong();
        return Result.ok(sessionService.listSessions(userId));
    }

    /**
     * 获取单个调研会话完整详情（含大纲、报告、编号引用池、轨迹事件与追问记录）。
     */
    @GetMapping("/{sessionNo}")
    public Result<SessionDetailVO> getSessionDetail(@PathVariable String sessionNo) {
        Long userId = StpUtil.getLoginIdAsLong();
        boolean isAdmin = StpUtil.hasRole("ADMIN");
        return Result.ok(sessionService.getSessionDetail(userId, isAdmin, sessionNo));
    }

    /**
     * 订阅调研会话 SSE 实时事件流（自动注入防 Nginx 缓冲响应头，通过 HttpOnly Cookie 鉴权）。
     */
    @GetMapping(value = "/{sessionNo}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamSession(
            @PathVariable String sessionNo,
            HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setCharacterEncoding("UTF-8");

        Long userId = StpUtil.getLoginIdAsLong();
        boolean isAdmin = StpUtil.hasRole("ADMIN");
        return sessionService.subscribeStream(userId, isAdmin, sessionNo);
    }

    /**
     * 人工确认或编辑研究大纲后恢复 StateGraph 检查点继续执行并行检索、审校与流式撰稿。
     */
    @PostMapping("/{sessionNo}/plan/approve")
    public Result<SessionSummaryVO> approvePlan(
            @PathVariable String sessionNo,
            @Valid @RequestBody ApprovePlanRequest request) {
        Long userId = StpUtil.getLoginIdAsLong();
        boolean isAdmin = StpUtil.hasRole("ADMIN");
        return Result.ok(sessionService.approvePlanAndResume(userId, isAdmin, sessionNo, request));
    }

    /**
     * 基于已完成的研究报告与编号引用证据池进行多轮深度追问。
     */
    @PostMapping("/{sessionNo}/chat")
    public Result<ResearchMessageVO> askFollowUp(
            @PathVariable String sessionNo,
            @Valid @RequestBody ChatMessageRequest request,
            HttpServletRequest httpRequest) {
        Long userId = StpUtil.getLoginIdAsLong();
        boolean isAdmin = StpUtil.hasRole("ADMIN");
        String clientIp = IpUtils.extractClientIp(httpRequest, quotaProperties.getTrustedProxies());
        return Result.ok(sessionService.askFollowUp(userId, isAdmin, clientIp, sessionNo, request));
    }
}
