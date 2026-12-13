package com.jiangnan.travel.security;

import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenBlacklistService {
    private static final String PREFIX = "blacklist:jwt:jti:";
    private final StringRedisTemplate redisTemplate;
    private final JwtUtil jwtUtil;

    public void blacklist(String token) {
        Claims claims = jwtUtil.parseToken(token);
        long remaining = claims.getExpiration().getTime() - System.currentTimeMillis();
        if (remaining <= 0 || claims.getId() == null) return;
        try {
            redisTemplate.opsForValue().set(PREFIX + claims.getId(), "1", Duration.ofMillis(remaining));
        } catch (DataAccessException e) {
            log.warn("会话撤销存储不可用");
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    public boolean isBlacklisted(String token) {
        return isBlacklisted(jwtUtil.parseToken(token));
    }

    public boolean isBlacklisted(Claims claims) {
        if (claims.getId() == null) return true;
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(PREFIX + claims.getId()));
        } catch (DataAccessException e) {
            log.warn("会话撤销存储不可用");
            return true;
        }
    }
}
