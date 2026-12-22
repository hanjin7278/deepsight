package com.deepsight.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.config.AdminProperties;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * 首次启动管理员账号自动引导器：
 * 若数据库中尚无任何 ADMIN 角色用户且配置了 DEEPSIGHT_ADMIN_PASSWORD，则自动创建初始管理员。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final SysUserMapper sysUserMapper;
    private final AdminProperties adminProperties;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        Long adminCount = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, "ADMIN")
        );
        if (adminCount != null && adminCount > 0) {
            return;
        }
        String rawPassword = adminProperties.getPassword();
        if (rawPassword == null || rawPassword.isBlank()) {
            log.info("当前数据库尚无 ADMIN 账号；如需自动创建初始管理员，请在环境变量中设置 DEEPSIGHT_ADMIN_PASSWORD。");
            return;
        }

        SysUser admin = new SysUser();
        admin.setUsername(adminProperties.getUsername().trim());
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        admin.setNickname("系统管理员");
        admin.setRole("ADMIN");
        admin.setStatus("ENABLED");
        admin.setPasswordUpdatedAt(OffsetDateTime.now());
        admin.setRemark("首次启动自动初始化管理员");
        sysUserMapper.insert(admin);
        log.info("已根据环境变量自动初始化管理员账号: {}", admin.getUsername());
    }
}
