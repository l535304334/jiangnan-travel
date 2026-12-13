package com.jiangnan.travel.websocket;

import com.jiangnan.travel.security.BrowserSession;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerEndpointConfig;
import java.util.List;
import java.util.Map;

/**
 * WebSocket 握手拦截器 — 从 Cookie 提取 JWT 存入 session userProperties。
 * 替代 URL query param 方式，避免 token 出现在代理/服务器日志中。
 */
public class JwtCookieConfigurator extends ServerEndpointConfig.Configurator {

    private static final String TOKEN_PROPERTY = "jwtToken";

    @Override
    public void modifyHandshake(ServerEndpointConfig sec, HandshakeRequest request, HandshakeResponse response) {
        Map<String, List<String>> headers = request.getHeaders();
        sec.getUserProperties().remove(TOKEN_PROPERTY);
        String origin = firstHeader(headers, "origin");
        String host = firstHeader(headers, "host");
        if (origin != null && (host == null || (!origin.equalsIgnoreCase("http://" + host)
                && !origin.equalsIgnoreCase("https://" + host)))) return;
        List<String> cookies = headers.entrySet().stream()
                .filter(header -> "cookie".equalsIgnoreCase(header.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse(null);
        String cookieName = BrowserSession.cookieName("/ws/driver-location".equals(sec.getPath()) ? "driver" : "user");
        if (cookies != null) {
            for (String cookie : cookies) {
                for (String pair : cookie.split(";\\s*")) {
                    String[] kv = pair.split("=", 2);
                    if (kv.length == 2 && cookieName.equals(kv[0].trim())) {
                        sec.getUserProperties().put(TOKEN_PROPERTY, kv[1].trim());
                        return;
                    }
                }
            }
        }
    }

    private String firstHeader(Map<String, List<String>> headers, String name) {
        return headers.entrySet().stream().filter(entry -> name.equalsIgnoreCase(entry.getKey()))
                .flatMap(entry -> entry.getValue().stream()).findFirst().orElse(null);
    }

    /** 从 session 中取出握手时存入的 JWT */
    public static String getToken(jakarta.websocket.Session session) {
        return (String) session.getUserProperties().get(TOKEN_PROPERTY);
    }
}
