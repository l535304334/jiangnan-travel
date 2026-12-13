package com.jiangnan.travel;

import com.jiangnan.travel.security.JwtUtil;
import com.jiangnan.travel.security.TokenBlacklistService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "jiangnan.websocket.enabled=false")
class SessionRevocationTest {
    @Autowired JwtUtil jwt;
    @Autowired TokenBlacklistService blacklist;

    @Test
    void revocationOnlyAffectsTheSelectedSession() {
        String passenger = jwt.generateToken(7001L, "fixture", "USER");
        String driver = jwt.generateToken(7001L, "fixture", "DRIVER");
        String secondPassengerSession = jwt.generateToken(7001L, "fixture", "USER");

        assertNotEquals(passenger, secondPassengerSession);
        blacklist.blacklist(passenger);

        assertTrue(blacklist.isBlacklisted(passenger));
        assertFalse(blacklist.isBlacklisted(driver));
        assertFalse(blacklist.isBlacklisted(secondPassengerSession));
    }
}
