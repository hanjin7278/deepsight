package com.deepsight;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.common.BizException;
import com.deepsight.common.SafeUrlGuard;
import com.deepsight.dto.ApprovePlanRequest;
import com.deepsight.dto.ChatMessageRequest;
import com.deepsight.dto.CreateSessionRequest;
import com.deepsight.dto.CreateUserRequest;
import com.deepsight.dto.ResearchPlan;
import com.deepsight.dto.SubQuestionItem;
import com.deepsight.entity.ResearchSession;
import com.deepsight.mapper.ResearchSessionMapper;
import com.deepsight.mapper.SysUserMapper;
import com.deepsight.service.ResearchSessionService;
import com.deepsight.service.UserService;
import com.deepsight.vo.CreatedUserCredentialVO;
import com.deepsight.vo.ResearchMessageVO;
import com.deepsight.vo.SessionDetailVO;
import com.deepsight.vo.SessionSummaryVO;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M2 端到端集成测试：
 * 验证 SSRF 安全拦截、预置精选案例加载、StateGraph 全链路（Planner -> HITL 人工确认大纲 -> 双路并行检索 -> Critic 审校 -> Writer 流式撰稿）
 * 以及编号引用池与报告上下文追问闭环。
 */
@Slf4j
@SpringBootTest
class DeepSightPipelineIntegrationTest {

    @Autowired
    private ResearchSessionService sessionService;

    @Autowired
    private UserService userService;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private ResearchSessionMapper sessionMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void safeUrlGuardShouldBlockLoopbackPrivateAndCloudMetadataAddresses() {
        assertThatThrownBy(() -> SafeUrlGuard.validateExternalUrl("http://127.0.0.1:8080/actuator/health"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> SafeUrlGuard.validateExternalUrl("http://169.254.169.254/latest/meta-data/"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> SafeUrlGuard.validateExternalUrl("http://100.100.100.200/latest/meta-data/"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> SafeUrlGuard.validateExternalUrl("http://192.168.1.1/admin"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> SafeUrlGuard.validateExternalUrl("file:///etc/passwd"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void shouldRunFullStateGraphPipelineWithHitlApprovalCitationsAndFollowUpChat() throws Exception {
        String tempUsername = "m2_guest_" + UUID.randomUUID().toString().substring(0, 6);
        CreateUserRequest createReq = new CreateUserRequest();
        createReq.setUsername(tempUsername);
        createReq.setNickname("M2测试访客");
        CreatedUserCredentialVO createdUser = userService.createGuestUser(createReq);
        Long testUserId = createdUser.getUserId();
        String testIp = "198.51.100.88";

        String sessionNo = null;
        try {
            // 1. 验证零成本预置精选案例已就绪
            List<SessionSummaryVO> initialList = sessionService.listSessions(testUserId);
            assertThat(initialList).anyMatch(s -> s.isPreset() && "COMPLETED".equals(s.getStatus()));

            // 2. 发起真实多智能体调研会话，等待进入 WAITING_APPROVAL 大纲人工确认中断态
            SessionSummaryVO created = sessionService.createSession(
                    testUserId,
                    testIp,
                    new CreateSessionRequest(
                            "DeepSight 中如何设计 StateGraph 人工确认大纲断点与 Redis Lua 配额防刷机制？",
                            List.of("KB", "WEB")
                    )
            );
            sessionNo = created.getSessionNo();

            SessionDetailVO waitingDetail = pollUntilStatus(testUserId, sessionNo, Set.of("WAITING_APPROVAL", "FAILED"), 45_000L);
            assertThat(waitingDetail.getStatus()).isEqualTo("WAITING_APPROVAL");
            assertThat(waitingDetail.getPlan()).isNotNull();
            assertThat(waitingDetail.getPlan().getSubQuestions()).isNotEmpty();
            log.info("M2 规划阶段挂起成功: sessionNo={}, 初始子问题数={}",
                    sessionNo, waitingDetail.getPlan().getSubQuestions().size());

            // 3. 模拟用户在前端修改并精简研究大纲为 2 个聚焦子问题（1 个 KB + 1 个 WEB），恢复图继续运行
            ResearchPlan editedPlan = new ResearchPlan(
                    "剖析 StateGraph HITL 断点解耦设计与 Redis Lua 双层配额预留方案",
                    List.of(
                            new SubQuestionItem(1, "为什么 interruptBefore 需要挂载在独立的 plan_review 节点而不是 research 节点？", "KB", true),
                            new SubQuestionItem(2, "Spring AI Alibaba StateGraph 开源生态与 Redis Lua 原子配额防刷实践", "WEB", true)
                    )
            );
            sessionService.approvePlanAndResume(testUserId, false, sessionNo, new ApprovePlanRequest(editedPlan));

            // 4. 轮询等待并行检索、Critic 审校与 Writer 流式撰稿全部完成
            SessionDetailVO completed = pollUntilStatus(testUserId, sessionNo, Set.of("COMPLETED", "FAILED"), 150_000L);
            log.info("M2 全链路完成: status={}, calls={}, tokens={}, citations={}, reportLen={}",
                    completed.getStatus(), completed.getModelCallCount(), completed.getTotalTokens(),
                    completed.getCitations().size(),
                    completed.getReportMd() == null ? 0 : completed.getReportMd().length());

            assertThat(completed.getStatus()).isEqualTo("COMPLETED");
            assertThat(completed.getReportMd()).isNotBlank();
            assertThat(completed.getReportMd()).contains("[1]");
            assertThat(completed.getCitations()).isNotEmpty();
            assertThat(completed.getModelCallCount()).isGreaterThanOrEqualTo(4);
            assertThat(completed.getTotalTokens()).isGreaterThan(100L);
            assertThat(completed.getTraceEvents())
                    .extracting(e -> e.getNodeName())
                    .contains("planner", "plan_review", "parallel_research", "critic", "writer");

            // 5. 基于生成的报告与证据池发起追问，验证角标提取与消息持久化
            ResearchMessageVO reply = sessionService.askFollowUp(
                    testUserId,
                    false,
                    testIp,
                    sessionNo,
                    new ChatMessageRequest("用一句话告诉我为什么不能把中断点直接设在 research 节点前？")
            );
            assertThat(reply.getRole()).isEqualTo("ASSISTANT");
            assertThat(reply.getContent()).isNotBlank();

            SessionDetailVO afterChat = sessionService.getSessionDetail(testUserId, false, sessionNo);
            assertThat(afterChat.getMessages()).hasSize(2);
        } finally {
            if (sessionNo != null) {
                sessionMapper.delete(new LambdaQueryWrapper<ResearchSession>().eq(ResearchSession::getSessionNo, sessionNo));
            }
            sysUserMapper.deleteById(testUserId);
            Set<String> quotaKeys = stringRedisTemplate.keys("ds:quota:*:" + testUserId + ":*");
            if (quotaKeys != null && !quotaKeys.isEmpty()) {
                stringRedisTemplate.delete(quotaKeys);
            }
            Set<String> ipKeys = stringRedisTemplate.keys("ds:quota:*198.51.100.88*");
            if (ipKeys != null && !ipKeys.isEmpty()) {
                stringRedisTemplate.delete(ipKeys);
            }
        }
    }

    private SessionDetailVO pollUntilStatus(long userId, String sessionNo, Set<String> targetStatuses, long timeoutMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        SessionDetailVO last = null;
        while (System.currentTimeMillis() < deadline) {
            last = sessionService.getSessionDetail(userId, false, sessionNo);
            if (targetStatuses.contains(last.getStatus())) {
                return last;
            }
            Thread.sleep(1000L);
        }
        return last;
    }
}
