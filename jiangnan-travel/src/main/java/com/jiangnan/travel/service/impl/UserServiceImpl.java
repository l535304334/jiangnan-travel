package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.dto.LoginRequest;
import com.jiangnan.travel.dto.RegisterRequest;
import com.jiangnan.travel.entity.User;
import com.jiangnan.travel.mapper.UserMapper;
import com.jiangnan.travel.security.JwtUtil;
import com.jiangnan.travel.security.LoginAttemptLimiter;
import com.jiangnan.travel.service.SmsGateway;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.security.SecureRandom;
import java.util.List;
import com.jiangnan.travel.service.UserService;
import com.jiangnan.travel.vo.LoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;
    private final CouponServiceImpl couponService;
    private final SmsGateway smsGateway;
    private final LoginAttemptLimiter loginAttempts;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String SMS_PREFIX = "sms:code:";
    private static final String LOGIN_ATTEMPT_PREFIX = "login:attempt:";
    private static final long SMS_CODE_EXPIRE = 5; // 5分钟
    private static final DefaultRedisScript<Long> CONSUME_CODE = new DefaultRedisScript<>("""
            local code = redis.call('GET', KEYS[1])
            if not code then return 0 end
            if code ~= ARGV[1] then
                local n = redis.call('INCR', KEYS[2])
                if n == 1 then redis.call('EXPIRE', KEYS[2], 300) end
                if n >= 5 then redis.call('DEL', KEYS[1], KEYS[2]) end
                return -1
            end
            redis.call('DEL', KEYS[1], KEYS[2])
            return 1
            """, Long.class);

    @Override
    public boolean smsAvailable() {
        return smsGateway.available();
    }

    @Override
    public void sendCode(String phone) {
        if (!smsAvailable()) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "短信服务暂不可用");
        }
        String rateKey = SMS_PREFIX + "rate:" + phone;
        if (!Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(rateKey, "1", 60, TimeUnit.SECONDS))) {
            throw new BusinessException(ErrorCode.RATE_LIMIT, "请60秒后再获取验证码");
        }
        String code = Integer.toString(RANDOM.nextInt(900000) + 100000);
        smsGateway.send(phone, code);
        redisTemplate.delete(SMS_PREFIX + "attempt:" + phone);
        redisTemplate.opsForValue().set(SMS_PREFIX + phone, code, SMS_CODE_EXPIRE, TimeUnit.MINUTES);
    }

    private void consumeCode(String phone, String suppliedCode) {
        Long result = redisTemplate.execute(CONSUME_CODE,
                List.of(SMS_PREFIX + phone, SMS_PREFIX + "attempt:" + phone), suppliedCode);
        if (result == null || result == 0) throw new BusinessException(ErrorCode.SMS_CODE_EXPIRED);
        if (result != 1) throw new BusinessException(ErrorCode.SMS_CODE_ERROR);
    }

    @Override
    public LoginVO login(LoginRequest request) {
        consumeCode(request.getPhone(), request.getCode());

        // 查找用户
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, request.getPhone()));
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        if (user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.USER_STATUS_DISABLED);
        }
        if (user.getStatus() == 2) {
            throw new BusinessException(ErrorCode.RISK_ACCOUNT_FROZEN);
        }

        // 更新最后登录时间
        user.setLastLoginTime(LocalDateTime.now());
        userMapper.updateById(user);

        // 生成JWT
        String token = jwtUtil.generateToken(user.getId(), user.getPhone(), "USER");

        return LoginVO.builder()
                .token(token)
                .userId(user.getId())
                .phone(user.getPhone())
                .nickname(user.getNickname())
                .avatar(user.getAvatar())
                .build();
    }

    @Override
    public LoginVO passwordLogin(com.jiangnan.travel.dto.PasswordLoginRequest request) {
        // 暴力破解防护：检查登录尝试次数
        String attemptKey = LOGIN_ATTEMPT_PREFIX + request.getPhone();
        loginAttempts.check(attemptKey);

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, request.getPhone()));
        if (user == null) {
            loginAttempts.failed(attemptKey);
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        if (user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.USER_STATUS_DISABLED);
        }
        if (user.getStatus() == 2) {
            throw new BusinessException(ErrorCode.RISK_ACCOUNT_FROZEN);
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            loginAttempts.failed(attemptKey);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        // 登录成功，清除尝试计数
        loginAttempts.succeeded(attemptKey);

        user.setLastLoginTime(LocalDateTime.now());
        userMapper.updateById(user);

        String token = jwtUtil.generateToken(user.getId(), user.getPhone(), "USER");
        return LoginVO.builder()
                .token(token)
                .userId(user.getId())
                .phone(user.getPhone())
                .nickname(user.getNickname())
                .avatar(user.getAvatar())
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO register(RegisterRequest request) {
        consumeCode(request.getPhone(), request.getCode());

        // 检查手机号是否已注册
        Long count = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getPhone, request.getPhone()));
        if (count > 0) {
            throw new BusinessException(ErrorCode.USER_PHONE_EXISTS);
        }

        // 创建用户
        User user = new User();
        user.setPhone(request.getPhone());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getNickname() != null ? request.getNickname() : "用户" + request.getPhone().substring(7));
        user.setStatus(1);
        user.setLastLoginTime(LocalDateTime.now());
        userMapper.insert(user);

        // 发放新用户优惠券
        couponService.grantNewUserCoupons(user.getId());

        // 生成JWT
        String token = jwtUtil.generateToken(user.getId(), user.getPhone(), "USER");

        return LoginVO.builder()
                .token(token)
                .userId(user.getId())
                .phone(user.getPhone())
                .nickname(user.getNickname())
                .avatar(user.getAvatar())
                .build();
    }

    @Override
    public User getProfile(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        user.setPassword(null);
        return user;
    }

    @Override
    public User updateProfile(Long userId, String nickname, String avatar, String phone) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        if (nickname != null) {
            user.setNickname(nickname);
        }
        if (avatar != null) {
            user.setAvatar(avatar);
        }
        if (phone != null) {
            // 检查手机号是否已被其他用户绑定
            User existing = userMapper.selectOne(
                    new LambdaQueryWrapper<User>().eq(User::getPhone, phone).ne(User::getId, userId));
            if (existing != null) {
                throw new BusinessException(ErrorCode.USER_PHONE_EXISTS);
            }
            user.setPhone(phone);
        }
        userMapper.updateById(user);
        user.setPassword(null);
        return user;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePassword(Long userId, String oldPassword, String newPassword) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException(ErrorCode.USER_PASSWORD_ERROR);
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userMapper.updateById(user);
    }

    @Override
    public Page<User> listUsers(int page, int size) {
        return userMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<User>().orderByDesc(User::getCreateTime));
    }

    @Override
    public void updateUserStatus(Long id, Integer status) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        user.setStatus(status);
        userMapper.updateById(user);
    }

    @Override
    public long countUsers() {
        return userMapper.selectCount(null);
    }
}
