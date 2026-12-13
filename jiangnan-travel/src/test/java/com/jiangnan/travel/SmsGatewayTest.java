package com.jiangnan.travel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.service.SmsGateway;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SmsGatewayTest {
    @Test
    void disabledGatewayReportsUnavailable() {
        var gateway = new SmsGateway("", "");
        assertFalse(gateway.available());
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE.getCode(),
                assertThrows(BusinessException.class, () -> gateway.send("fixture", "000000")).getCode());
    }

    @Test
    void sendsExpectedJsonToConfiguredLocalTestGateway() throws Exception {
        var request = new AtomicReference<String>();
        var authorization = new AtomicReference<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/sms", exchange -> {
            try (exchange) {
                request.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                exchange.sendResponseHeaders(204, -1);
            }
        });
        server.start();
        try {
            String token = java.util.UUID.randomUUID().toString();
            var gateway = new SmsGateway("http://127.0.0.1:" + server.getAddress().getPort() + "/sms", token);
            assertTrue(gateway.available());
            gateway.send("fixture", "000000");
            var json = new ObjectMapper().readTree(request.get());
            assertEquals("fixture", json.get("phone").asText());
            assertEquals("000000", json.get("code").asText());
            assertTrue(("Bearer " + token).equals(authorization.get()));
        } finally {
            server.stop(0);
        }
    }
}
