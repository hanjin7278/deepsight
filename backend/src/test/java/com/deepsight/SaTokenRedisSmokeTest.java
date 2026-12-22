package com.deepsight;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import cn.dev33.satoken.json.SaJsonTemplateForJackson3;
import com.deepsight.dto.LoginRequest;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysUserMapper;
import com.deepsight.service.AuthService;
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
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M0 冒烟验证 2：Sa-Token 1.46.0 + Redis 7.4 + Jackson 3 登录、Cookie 鉴权与重置密码强制踢下线验证。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SaTokenRedisSmokeTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthService authService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldLoginPersistInRedisAndKickoutImmediatelyOnPasswordReset() throws Exception {
        // 确认 Sa-Token 已自动装配 Redis 存储实现与 Jackson 3 序列化插件
        assertThat(SaManager.getSaTokenDao()).isInstanceOf(SaTokenDaoForRedisTemplate.class);
        assertThat(SaManager.getSaJsonTemplate()).isInstanceOf(SaJsonTemplateForJackson3.class);

        String username = "m0_guest_" + UUID.randomUUID().toString().substring(0, 8);
        String rawPassword = "InitPass#2026";

        SysUser guest = new SysUser();
        guest.setUsername(username);
        guest.setPasswordHash(passwordEncoder.encode(rawPassword));
        guest.setNickname("M0 面试官体验号");
        guest.setRole("GUEST");
        guest.setStatus("ENABLED");
        guest.setExpireAt(OffsetDateTime.now().plusDays(7));
        sysUserMapper.insert(guest);

        try {
            // 1. 未登录访问受保护接口 -> 401
            mockMvc.perform(get("/api/auth/me"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(40100));

            // 2. 使用正确用户名密码登录 -> 200 并写入 HttpOnly Cookie ds_token
            String loginJson = objectMapper.writeValueAsString(new LoginRequest(username, rawPassword));
            MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.username").value(username))
                    .andReturn();

            Cookie tokenCookie = loginResult.getResponse().getCookie("ds_token");
            assertThat(tokenCookie).isNotNull();
            assertThat(tokenCookie.isHttpOnly()).isTrue();

            // 确认 Token 已真实写入 Redis
            Set<String> redisKeys = stringRedisTemplate.keys("*:" + tokenCookie.getValue());
            assertThat(redisKeys).isNotEmpty();

            // 3. 携带 Cookie 访问 /api/auth/me -> 200
            mockMvc.perform(get("/api/auth/me").cookie(tokenCookie))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.role").value("GUEST"));

            // 4. 管理员重置密码并踢下线 -> 原 Cookie 立即返回 401
            authService.resetPasswordAndKickout(guest.getId(), "NewPass#9999");

            mockMvc.perform(get("/api/auth/me").cookie(tokenCookie))
                    .andExpect(status().isUnauthorized());
        } finally {
            authService.resetPasswordAndKickout(guest.getId(), "Cleanup#0000");
            sysUserMapper.deleteById(guest.getId());
        }
    }
}
