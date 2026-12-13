package com.jiangnan.travel.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

@Component
public class SmsGateway {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final URI endpoint;
    private final String token;

    public SmsGateway(@Value("${sms.gateway.url:}") String endpoint, @Value("${sms.gateway.token:}") String token) {
        this.endpoint = endpoint.isBlank() ? null : URI.create(endpoint);
        this.token = token;
        if (this.endpoint != null) {
            String scheme = this.endpoint.getScheme();
            String host = this.endpoint.getHost();
            boolean localHttp = "http".equalsIgnoreCase(scheme) && "127.0.0.1".equals(host);
            if (host == null || this.endpoint.getUserInfo() != null || (!"https".equalsIgnoreCase(scheme) && !localHttp)) {
                throw new IllegalArgumentException("SMS_GATEWAY_URL 必须使用 HTTPS 或隔离测试回环地址");
            }
        }
    }

    public boolean available() {
        return endpoint != null && !token.isBlank();
    }

    public void send(String phone, String code) {
        if (!available()) throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
        try {
            String body = json.writeValueAsString(Map.of("phone", phone, "code", code));
            HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "短信服务暂不可用");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "短信发送已中断");
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "短信服务暂不可用");
        }
    }
}
