package com.jiangnan.travel.websocket;

import com.jiangnan.travel.security.JwtUtil;
import com.jiangnan.travel.security.AccountState;
import com.jiangnan.travel.enums.OrderStatus;
import com.jiangnan.travel.entity.Driver;
import com.jiangnan.travel.mapper.DriverMapper;
import com.jiangnan.travel.mapper.OrderMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.security.TokenBlacklistService;
import jakarta.websocket.*;
import jakarta.websocket.server.ServerEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Component
@ServerEndpoint(value = "/ws/driver-location", configurator = JwtCookieConfigurator.class)
public class DriverLocationServer {

    private static JwtUtil jwtUtil;
    private static DriverMapper driverMapper;
    private static OrderMapper orderMapper;
    private static final String DRIVER_ID = "driverId";

    @Autowired
    public void setMappers(DriverMapper drivers, OrderMapper orders) {
        driverMapper = drivers;
        orderMapper = orders;
    }
    private static TokenBlacklistService blacklistService;
    private static AccountState accountState;

    @Autowired
    public void setAccountState(AccountState state) {
        DriverLocationServer.accountState = state;
    }
    private static final ConcurrentHashMap<Long, Session> driverSessions = new ConcurrentHashMap<>();
    /** L-05 修复：全局连接数限流，防止 WebSocket DoS */
    private static final AtomicInteger totalConnections = new AtomicInteger(0);
    private static final int MAX_TOTAL_CONNECTIONS = 500;

    @Autowired
    public void setJwtUtil(JwtUtil jwtUtil) {
        DriverLocationServer.jwtUtil = jwtUtil;
    }

    @Autowired
    public void setBlacklistService(TokenBlacklistService blacklistService) {
        DriverLocationServer.blacklistService = blacklistService;
    }

    @OnOpen
    public void onOpen(Session session) {
        String token = JwtCookieConfigurator.getToken(session);
        if (token == null || !jwtUtil.validateToken(token) ||
                !"DRIVER".equals(jwtUtil.getRole(token)) ||
                blacklistService.isBlacklisted(token) || !accountState.active(jwtUtil.getUserId(token), "DRIVER")) {
            try { session.close(); } catch (Exception ignored) {}
            return;
        }
        Driver driver = driverMapper.selectOne(new LambdaQueryWrapper<Driver>()
                .eq(Driver::getUserId, jwtUtil.getUserId(token)).eq(Driver::getVerifyStatus, 1));
        if (driver == null) {
            try { session.close(); } catch (IOException e) { log.debug("关闭 WebSocket 失败"); }
            return;
        }
        if (totalConnections.incrementAndGet() > MAX_TOTAL_CONNECTIONS) {
            totalConnections.decrementAndGet();
            log.warn("WebSocket 全局连接数超过上限 {}，拒绝新连接", MAX_TOTAL_CONNECTIONS);
            try { session.close(); } catch (Exception ignored) {}
            return;
        }
        Long driverId = driver.getId();
        session.getUserProperties().put(DRIVER_ID, driverId);
        Session previous = driverSessions.put(driverId, session);
        if (previous != null) {
            try { previous.close(); } catch (IOException e) { log.debug("关闭旧 WebSocket 失败"); }
        }
        log.info("司机[{}] WS 已连接", driverId);
    }

    @OnMessage(maxMessageSize = 128)
    public void onMessage(String message, Session session) {
        // message: "ping" -> "pong" 或 "orderId,lat,lng" -> 转发给订单订阅者
        Long driverId = getDriverId(session);
        if (driverId == null || driverSessions.get(driverId) != session) return;
        String token = JwtCookieConfigurator.getToken(session);
        if (!jwtUtil.validateToken(token) || blacklistService.isBlacklisted(token)
                || !accountState.active(jwtUtil.getUserId(token), "DRIVER")) {
            try { session.close(); } catch (IOException e) { log.debug("关闭失效 WebSocket 失败"); }
            return;
        }
        String trimmed = message.trim();
        if ("ping".equals(trimmed)) {
            try { session.getBasicRemote().sendText("pong"); } catch (IOException ignored) {}
        } else if (trimmed.contains(",")) {
            String[] parts = trimmed.split(",");
            if (parts.length >= 3) {
                try {
                    Long orderId = Long.parseLong(parts[0].trim());
                    BigDecimal lat = new BigDecimal(parts[1].trim());
                    BigDecimal lng = new BigDecimal(parts[2].trim());
                    var order = orderMapper.selectById(orderId);
                    if (order == null || !driverId.equals(order.getDriverId())
                            || order.getStatus() != OrderStatus.IN_PROGRESS.getCode()
                            || !validScale(lat) || !validScale(lng)
                            || lat.abs().compareTo(BigDecimal.valueOf(90)) > 0
                            || lng.abs().compareTo(BigDecimal.valueOf(180)) > 0) return;
                    String json = String.format(
                        "{\"type\":\"DRIVER_LOCATION\",\"orderId\":%d,\"lat\":%s,\"lng\":%s}",
                        orderId, lat.toPlainString(), lng.toPlainString()
                    );
                    OrderTrackingServer.pushOrderUpdate(orderId, json);
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    private boolean validScale(BigDecimal coordinate) {
        return coordinate.scale() >= 0 && coordinate.scale() <= 8 && coordinate.precision() <= 11;
    }

    @OnClose
    public void onClose(Session session) {
        Long driverId = getDriverId(session);
        if (driverId != null) {
            driverSessions.remove(driverId, session);
            session.getUserProperties().remove(DRIVER_ID);
            totalConnections.decrementAndGet();
            log.info("司机[{}] WS 已断开", driverId);
        }
    }

    @OnError
    public void onError(Session session, Throwable e) {
        onClose(session);
    }

    public static void sendToDriver(Long driverId, String msg) {
        Session s = driverSessions.get(driverId);
        if (s != null && s.isOpen()) {
            try { s.getBasicRemote().sendText(msg); } catch (IOException ignored) {}
        }
    }

    private Long getDriverId(Session session) {
        return (Long) session.getUserProperties().get(DRIVER_ID);
    }
}
