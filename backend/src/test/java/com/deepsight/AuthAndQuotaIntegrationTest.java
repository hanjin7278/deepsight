package com.deepsight;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.common.BizException;
import com.deepsight.common.ErrorCode;
import com.deepsight.dto.CreateUserRequest;
import com.deepsight.dto.LoginRequest;
import com.deepsight.dto.UpdateUserRequest;
import com.deepsight.entity.SysLoginLog;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysLoginLogMapper;
import com.deepsight.mapper.SysUserMapper;
import com.deepsight.service.QuotaService;
import com.deepsight.vo.QuotaStatusVO;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M0.5 鉴权管理与 Redis Lua 原子配额集成测试：
 * 覆盖登录失败防爆破锁定、失败日志独立事务落库、ADMIN/GUEST 角色隔离、禁用踢下线以及多线程并发配额防超发。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthAndQuotaIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private SysLoginLogMapper sysLoginLogMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldLockAfterFiveFailedLoginsAndPersistFailureAuditLogs() throws Exception {
        String username = "lock_test_" + UUID.randomUUID().toString().substring(0, 8);
        String fakeIp = "10.99.88." + (int) (Math.random() * 200 + 10);
        String body = objectMapper.writeValueAsString(new LoginRequest(username, "WrongPass!"));

        try {
            for (int i = 0; i < 5; i++) {
                mockMvc.perform(post("/api/auth/login")
                                .header("X-Real-IP", fakeIp)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.code").value(ErrorCode.AUTH_FAILED.getCode()));
            }

            // 第 6 次尝试应触发 15 分钟防爆破锁定（429 ACCOUNT_LOCKED）
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Real-IP", fakeIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_LOCKED.getCode()));

            // 验证即使登录抛异常，REQUIRES_NEW 事务仍将 6 条失败记录落库到 sys_login_log
            Long logCount = sysLoginLogMapper.selectCount(
                    new LambdaQueryWrapper<SysLoginLog>().eq(SysLoginLog::getUsername, username)
            );
            assertThat(logCount).isEqualTo(6L);
        } finally {
            stringRedisTemplate.delete("ds:login:fail:ip:" + fakeIp);
            stringRedisTemplate.delete("ds:login:fail:user:" + username);
            sysLoginLogMapper.delete(
                    new LambdaQueryWrapper<SysLoginLog>().eq(SysLoginLog::getUsername, username)
            );
        }
    }

    @Test
    void shouldEnforceAdminRoleManageGuestAccountAndAtomicQuotaUnderConcurrency() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminUsername = "admin_" + suffix;
        String adminPass = "AdminStrong#2026";
        String guestUsername = "hr_" + suffix;
        String testIp = "10.77.66." + (int) (Math.random() * 200 + 10);

        SysUser admin = new SysUser();
        admin.setUsername(adminUsername);
        admin.setPasswordHash(passwordEncoder.encode(adminPass));
        admin.setNickname("测试管理员");
        admin.setRole("ADMIN");
        admin.setStatus("ENABLED");
        sysUserMapper.insert(admin);

        Long createdGuestId = null;
        try {
            // 1. 管理员登录
            MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new LoginRequest(adminUsername, adminPass))))
                    .andExpect(status().isOk())
                    .andReturn();
            Cookie adminCookie = adminLogin.getResponse().getCookie("ds_token");
            assertThat(adminCookie).isNotNull();

            // 2. 管理员创建体验账号（个性化设置每日最多 3 次调研会话）
            CreateUserRequest createReq = new CreateUserRequest(
                    guestUsername,
                    "字节跳动面试官",
                    OffsetDateTime.now().plusDays(14),
                    3,
                    10,
                    100,
                    "投递 AI Agent 岗"
            );
            MvcResult createRes = mockMvc.perform(post("/api/admin/users")
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(createReq)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.username").value(guestUsername))
                    .andReturn();

            JsonNode createData = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("data");
            createdGuestId = createData.get("userId").asLong();
            String guestPlainPass = createData.get("plainPassword").asText();
            assertThat(guestPlainPass).hasSize(12);

            // 3. 体验账号使用一次性明文密码登录
            MvcResult guestLogin = mockMvc.perform(post("/api/auth/login")
                            .header("X-Real-IP", testIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new LoginRequest(guestUsername, guestPlainPass))))
                    .andExpect(status().isOk())
                    .andReturn();
            Cookie guestCookie = guestLogin.getResponse().getCookie("ds_token");
            assertThat(guestCookie).isNotNull();

            // 4. GUEST 访问 /api/admin/users 必须返回 403 FORBIDDEN
            mockMvc.perform(get("/api/admin/users").cookie(guestCookie))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

            // 5. 8 个线程并发抢占该 GUEST 账号的调研会话额度（上限为 3），必须严格成功 3 次、超额拒绝 5 次
            int threads = 8;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(threads);
            AtomicInteger passed = new AtomicInteger(0);
            AtomicInteger rejected = new AtomicInteger(0);
            final Long targetGuestId = createdGuestId;

            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        quotaService.checkAndReserveSessionQuota(targetGuestId, testIp);
                        passed.incrementAndGet();
                    } catch (BizException ex) {
                        if (ex.getErrorCode() == ErrorCode.QUOTA_EXCEEDED) {
                            rejected.incrementAndGet();
                        }
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            ready.await();
            start.countDown();
            done.await();
            pool.shutdown();

            assertThat(passed.get()).isEqualTo(3);
            assertThat(rejected.get()).isEqualTo(5);

            // 记录 2 次模型调用，查询 /api/quota/me 验证实时统计
            quotaService.recordModelUsage(createdGuestId, testIp, 1500L);
            quotaService.recordModelUsage(createdGuestId, testIp, 1200L);

            QuotaStatusVO statusVO = quotaService.getQuotaStatus(createdGuestId, testIp);
            assertThat(statusVO.getEffectiveRemainingSessions()).isZero();
            assertThat(statusVO.getUserUsedSessions()).isEqualTo(3);
            assertThat(statusVO.getUserUsedModelCalls()).isEqualTo(2);

            // 6. 管理员禁用该体验账号 -> 该体验账号的活跃 Cookie 立即失效
            UpdateUserRequest disableReq = new UpdateUserRequest(
                    "字节跳动面试官",
                    "DISABLED",
                    null,
                    3,
                    10,
                    100,
                    "面试结束回收"
            );
            mockMvc.perform(put("/api/admin/users/" + createdGuestId)
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(disableReq)))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/quota/me").cookie(guestCookie))
                    .andExpect(status().isUnauthorized());
        } finally {
            List<String> toDelete = new ArrayList<>();
            if (createdGuestId != null) {
                Set<String> uKeys = stringRedisTemplate.keys("ds:quota:*:user:" + createdGuestId + ":*");
                if (uKeys != null) {
                    toDelete.addAll(uKeys);
                }
                sysUserMapper.deleteById(createdGuestId);
            }
            Set<String> ipKeys = stringRedisTemplate.keys("ds:quota:*:ip:" + testIp + ":*");
            if (ipKeys != null) {
                toDelete.addAll(ipKeys);
            }
            if (!toDelete.isEmpty()) {
                stringRedisTemplate.delete(toDelete);
            }
            sysLoginLogMapper.delete(
                    new LambdaQueryWrapper<SysLoginLog>().in(SysLoginLog::getUsername, List.of(adminUsername, guestUsername))
            );
            sysUserMapper.deleteById(admin.getId());
        }
    }
}
