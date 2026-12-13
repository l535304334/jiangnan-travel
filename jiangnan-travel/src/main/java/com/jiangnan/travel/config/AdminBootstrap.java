package com.jiangnan.travel.config;

import com.jiangnan.travel.entity.Admin;
import com.jiangnan.travel.mapper.AdminMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
@Profile("prod")
@ConditionalOnProperty(name = "admin.bootstrap.enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {
    private final AdminMapper admins;
    private final PasswordEncoder encoder;
    private final String username;
    private final String password;

    public AdminBootstrap(AdminMapper admins, PasswordEncoder encoder,
                          @Value("${admin.bootstrap.username:}") String username,
                          @Value("${admin.bootstrap.password:}") String password) {
        this.admins = admins;
        this.encoder = encoder;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (admins.selectCount(null) > 0) return;
        if (!username.matches("[A-Za-z0-9_.-]{3,32}") || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("初始管理员需配置有效用户名和至少 12 位密码");
        }
        Admin admin = new Admin();
        admin.setUsername(username);
        admin.setPassword(encoder.encode(password));
        admin.setRealName("系统管理员");
        admin.setRole("super_admin");
        admin.setStatus(1);
        admins.insert(admin);
    }
}
