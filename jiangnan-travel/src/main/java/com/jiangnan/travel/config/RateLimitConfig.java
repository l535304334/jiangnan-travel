package com.jiangnan.travel.config;

import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.concurrent.TimeUnit;

@Configuration
@RequiredArgsConstructor
public class RateLimitConfig implements WebMvcConfigurer {

    private final StringRedisTemplate redisTemplate;
    @Value("${jiangnan-security.trust-reverse-proxy:false}")
    private boolean trustReverseProxy;
    @Value("${jiangnan-security.requests-per-minute:60}")
    private int requestsPerMinute;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RateLimitInterceptor(redisTemplate, trustReverseProxy, requestsPerMinute))
                .addPathPatterns("/api/**")
                .excludePathPatterns("/swagger-ui/**", "/v3/api-docs/**", "/doc.html", "/webjars/**");
    }

    static class RateLimitInterceptor implements HandlerInterceptor {

        private final StringRedisTemplate redisTemplate;
        private static final String RATE_LIMIT_PREFIX = "rate:limit:";
        private static final int WINDOW_SECONDS = 60;

        private final boolean trustReverseProxy;
        private final int limit;

        RateLimitInterceptor(StringRedisTemplate redisTemplate, boolean trustReverseProxy, int limit) {
            if (limit <= 0) throw new IllegalArgumentException("requests-per-minute must be positive");
            this.limit = limit;
            this.trustReverseProxy = trustReverseProxy;
            this.redisTemplate = redisTemplate;
        }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                                 Object handler) {
            String ip = getClientIp(request, trustReverseProxy);
            String key = RATE_LIMIT_PREFIX + ip;

            Long count = redisTemplate.opsForValue().increment(key);
            if (count == 1) {
                redisTemplate.expire(key, WINDOW_SECONDS, TimeUnit.SECONDS);
            }
            if (count != null && count > limit) {
                throw new BusinessException(ErrorCode.RATE_LIMIT);
            }
            return true;
        }
    }

    static String getClientIp(HttpServletRequest request, boolean trustReverseProxy) {
        String upstream = trustReverseProxy ? request.getHeader("X-Real-IP") : null;
        return upstream != null && !upstream.isBlank() ? upstream : request.getRemoteAddr();
    }
}
