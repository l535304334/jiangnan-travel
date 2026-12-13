package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.entity.Admin;
import com.jiangnan.travel.mapper.AdminMapper;
import com.jiangnan.travel.security.JwtUtil;
import com.jiangnan.travel.service.AdminService;
import com.jiangnan.travel.vo.LoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.jiangnan.travel.security.LoginAttemptLimiter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import java.util.Locale;


@Slf4j
@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {

    private final AdminMapper adminMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginAttemptLimiter loginAttempts;

    private static final String ADMIN_LOGIN_PREFIX = "login:admin:";

    @Override
    public LoginVO login(String username, String password) {
        Admin admin = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>().eq(Admin::getUsername, username));
        String attemptKey = ADMIN_LOGIN_PREFIX + (admin == null
                ? "unknown:" + username.toLowerCase(Locale.ROOT) : admin.getId());
        loginAttempts.check(attemptKey);
        if (admin == null || !Integer.valueOf(1).equals(admin.getStatus())) {
            loginAttempts.failed(attemptKey);
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (!passwordEncoder.matches(password, admin.getPassword())) {
            loginAttempts.failed(attemptKey);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        loginAttempts.succeeded(attemptKey);

        String token = jwtUtil.generateToken(admin.getId(), admin.getUsername(), "ADMIN");
        return LoginVO.builder()
                .token(token).userId(admin.getId())
                .phone(admin.getUsername()).nickname(admin.getRealName()).build();
    }


}
