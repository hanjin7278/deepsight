package com.deepsight.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Collections;
import java.util.List;

/**
 * Sa-Token 鉴权与路由拦截配置类。
 */
@Configuration
@RequiredArgsConstructor
public class SaTokenConfig implements WebMvcConfigurer {

    private final SysUserMapper sysUserMapper;

    /**
     * 密码加密器：统一使用 BCrypt。
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Sa-Token 角色权限数据源：按登录用户 ID 从 sys_user 读取角色。
     */
    @Bean
    public StpInterface stpInterface() {
        return new StpInterface() {
            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                return Collections.emptyList();
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                Long userId = Long.valueOf(String.valueOf(loginId));
                SysUser user = sysUserMapper.selectById(userId);
                if (user == null || !"ENABLED".equals(user.getStatus())) {
                    return Collections.emptyList();
                }
                return Collections.singletonList(user.getRole());
            }
        };
    }

    /**
     * 注册全局路由鉴权拦截器：除登录接口与健康检查外，全部 /api/** 必须登录，/api/admin/** 必须具备 ADMIN 角色。
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> {
                    SaRouter.match("/api/**")
                            .notMatch("/api/auth/login")
                            .check(r -> StpUtil.checkLogin());
                    SaRouter.match("/api/admin/**")
                            .check(r -> StpUtil.checkRole("ADMIN"));
                }))
                .addPathPatterns("/api/**");
    }
}
