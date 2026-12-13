package com.jiangnan.travel.security;

import com.jiangnan.travel.vo.LoginVO;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

@Component
public class BrowserSession {
    public static final String ROLE_HEADER = "X-Jiangnan-Role";
    public static final String TOKEN_ATTRIBUTE = BrowserSession.class.getName() + ".token";
    private static final Set<String> ROLES = Set.of("user", "driver", "admin");
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private final JwtUtil jwt;
    private final TokenBlacklistService blacklist;
    private final boolean trustProxy;
    private final boolean httpsOnly;

    public BrowserSession(JwtUtil jwt, TokenBlacklistService blacklist,
                          @Value("${jiangnan-security.trust-reverse-proxy:false}") boolean trustProxy,
                          @Value("${BROWSER_SESSION_HTTPS_ONLY:false}") boolean httpsOnly) {
        this.jwt = jwt;
        this.blacklist = blacklist;
        this.trustProxy = trustProxy;
        this.httpsOnly = httpsOnly;
    }

    public boolean needsOriginCheck(HttpServletRequest request) {
        return request.getHeader(ROLE_HEADER) != null && !SAFE_METHODS.contains(request.getMethod());
    }

    public boolean sameOrigin(HttpServletRequest request) {
        String host = request.getHeader(HttpHeaders.HOST);
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        return host != null && origin != null && origin.equalsIgnoreCase((secure(request) ? "https://" : "http://") + host);
    }

    public String readToken(HttpServletRequest request) {
        String role = request.getHeader(ROLE_HEADER);
        if (role == null || !ROLES.contains(role) || request.getCookies() == null) return null;
        String name = cookieName(role);
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }

    public boolean matchesRoleHeader(HttpServletRequest request, String actualRole) {
        String requested = request.getHeader(ROLE_HEADER);
        return requested == null || (actualRole != null && requested.equals(actualRole.toLowerCase(Locale.ROOT)));
    }

    public LoginVO login(String role, Supplier<LoginVO> loginAction, HttpServletRequest request,
                         HttpServletResponse response) {
        String requestedRole = request.getHeader(ROLE_HEADER);
        if (requestedRole != null && !role.equals(requestedRole)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST);
        }
        LoginVO login = loginAction.get();
        if (requestedRole != null) {
            Claims claims = jwt.parseToken(login.getToken());
            sendCookie(request, response, role, login.getToken(), Duration.ofMillis(jwt.getRemainingMs(login.getToken())));
            login.setSessionId(claims.getId());
            login.setExpiresAt(claims.getExpiration().getTime());
            login.setToken(null);
        }
        return login;
    }

    public void revoke(HttpServletRequest request, HttpServletResponse response) {
        if (request.getAttribute(TOKEN_ATTRIBUTE) instanceof String token) {
            blacklist.blacklist(token);
            String role = jwt.getRole(token).toLowerCase(Locale.ROOT);
            if (role.equals(request.getHeader(ROLE_HEADER))) {
                sendCookie(request, response, role, "", Duration.ZERO);
            }
        }
    }

    private void sendCookie(HttpServletRequest request, HttpServletResponse response, String role,
                            String token, Duration ttl) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(cookieName(role), token)
                .path("/").secure(secure(request)).httpOnly(true).sameSite("Strict").maxAge(ttl).build().toString());
    }

    private boolean secure(HttpServletRequest request) {
        return httpsOnly || request.isSecure() || (trustProxy && "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto")));
    }

    public static String cookieName(String role) {
        return "jn_" + role;
    }
}
