package com.jiangnan.travel;

import com.jiangnan.travel.security.BrowserSession;
import com.jiangnan.travel.security.JwtUtil;
import com.jiangnan.travel.security.TokenBlacklistService;
import com.jiangnan.travel.vo.LoginVO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class BrowserSessionTest {
    private JwtUtil jwt() {
        var jwt = new JwtUtil();
        ReflectionTestUtils.setField(jwt, "secret", java.util.UUID.randomUUID().toString());
        ReflectionTestUtils.setField(jwt, "expiration", 60_000L);
        return jwt;
    }

    @Test
    void browserModeUsesSecureCookieAndMatchesTheOrigin() {
        var jwt = jwt();
        var session = new BrowserSession(jwt, mock(TokenBlacklistService.class), true, true);
        var request = new MockHttpServletRequest("POST", "/api/driver/login");
        request.addHeader("Host", "travel.example");
        request.addHeader("Origin", "https://travel.example");
        request.addHeader(BrowserSession.ROLE_HEADER, "driver");
        var response = new MockHttpServletResponse();

        assertTrue(session.needsOriginCheck(request));
        assertTrue(session.sameOrigin(request));
        var login = session.login("driver", () -> LoginVO.builder().token(jwt.generateToken(9L, "fixture", "DRIVER")).build(),
                request, response);
        assertNull(login.getToken());
        assertNotNull(login.getSessionId());
        String cookie = response.getHeader("Set-Cookie");
        for (String part : new String[]{"jn_driver=", "Path=/", "HttpOnly", "Secure", "SameSite=Strict"}) {
            assertTrue(cookie.contains(part));
        }
    }

    @Test
    void standaloneApiRetainsBearerLogin() {
        var jwt = jwt();
        var session = new BrowserSession(jwt, mock(TokenBlacklistService.class), false, false);
        var request = new MockHttpServletRequest("POST", "/api/user/login-password");
        var response = new MockHttpServletResponse();
        String token = jwt.generateToken(7L, "fixture", "USER");
        assertFalse(session.needsOriginCheck(request));
        assertTrue(token.equals(session.login("user", () -> LoginVO.builder().token(token).build(), request, response).getToken()));
        assertNull(response.getHeader("Set-Cookie"));
    }

    @Test
    void mismatchedBrowserRoleIsRejectedBeforeLoginStarts() {
        var session = new BrowserSession(jwt(), mock(TokenBlacklistService.class), false, false);
        var request = new MockHttpServletRequest("POST", "/api/user/register");
        request.addHeader(BrowserSession.ROLE_HEADER, "driver");
        assertThrows(com.jiangnan.travel.common.BusinessException.class, () ->
                session.login("user", () -> fail("unexpected account write"), request, new MockHttpServletResponse()));
    }
}
