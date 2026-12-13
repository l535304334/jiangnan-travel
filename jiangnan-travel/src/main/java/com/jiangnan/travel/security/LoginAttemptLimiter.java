package com.jiangnan.travel.security;

import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class LoginAttemptLimiter {
    private static final int MAX_ATTEMPTS = 5;
    private static final DefaultRedisScript<Long> COUNT_FAILURE = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]); if n == 1 then redis.call('EXPIRE', KEYS[1], 900) end; return n",
            Long.class);
    private final StringRedisTemplate redis;

    public void check(String key) {
        String attempts = redis.opsForValue().get(key);
        if (attempts != null && Long.parseLong(attempts) >= MAX_ATTEMPTS) {
            throw new BusinessException(ErrorCode.RATE_LIMIT);
        }
    }

    public void failed(String key) {
        redis.execute(COUNT_FAILURE, List.of(key));
    }

    public void succeeded(String key) {
        redis.delete(key);
    }
}
