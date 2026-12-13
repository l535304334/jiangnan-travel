package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.entity.Driver;
import com.jiangnan.travel.entity.Order;
import com.jiangnan.travel.entity.OrderEvent;
import com.jiangnan.travel.enums.DriverStatus;
import com.jiangnan.travel.enums.OrderStatus;
import com.jiangnan.travel.mapper.DriverMapper;
import com.jiangnan.travel.mapper.OrderEventMapper;
import com.jiangnan.travel.mapper.OrderMapper;
import com.jiangnan.travel.service.ConcurrentDispatchService;
import com.jiangnan.travel.service.DispatchMetricsService;
import com.jiangnan.travel.service.DriverContext;
import com.jiangnan.travel.service.NotificationService;
import com.jiangnan.travel.service.ScoringEngine;
import com.jiangnan.travel.vo.OrderVO;
import com.jiangnan.travel.websocket.OrderTrackingServer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** 派单事务锁定订单行，选司机时跳过被其他事务锁住的司机行。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConcurrentDispatchServiceImpl implements ConcurrentDispatchService {

    private final OrderMapper orderMapper;
    private final DriverMapper driverMapper;
    private final OrderEventMapper orderEventMapper;
    private final ScoringEngine scoringEngine;
    private final DispatchMetricsService metricsService;
    private final NotificationService notificationService;
    private final TransactionTemplate transactionTemplate;

    private static final int MAX_CANDIDATES = 10;
    private static final int MAX_ASSIGN_ATTEMPTS = 3;

    @Override
    public OrderVO dispatchWithDriverLock(Long orderId) {
        long startMs = System.currentTimeMillis();
        return transactionTemplate.execute(status -> {
            Order order = orderMapper.selectForUpdate(orderId);
            if (order == null) {
                throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
            }
            OrderStatus current = OrderStatus.fromCode(order.getStatus());
            if (current == OrderStatus.DRIVER_ASSIGNED) {
                return toVO(order, driverMapper.selectById(order.getDriverId()));
            }
            if (!OrderStatus.DRIVER_ASSIGNED.canTransitionFrom(current)) {
                throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
            }

            int attemptCount = countAttempts(orderId);
            if (attemptCount >= MAX_ASSIGN_ATTEMPTS) {
                metricsService.recordFailure(orderId, "max attempts exceeded", attemptCount,
                        System.currentTimeMillis() - startMs);
                throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR, "已超过最大派单次数");
            }

            List<Driver> candidates = findCandidates(order);
            for (int i = 0; i < Math.min(candidates.size(), MAX_CANDIDATES); i++) {
                Driver candidate = candidates.get(i);
                Driver fresh = driverMapper.tryLockForDispatch(candidate.getId());
                if (fresh == null || !Integer.valueOf(1).equals(fresh.getVerifyStatus())
                        || !DriverStatus.fromCode(fresh.getStatus()).canAcceptDispatch()) {
                    continue;
                }
                assignOrderToDriver(order, fresh, attemptCount + 1);
                OrderVO assignment = toVO(order, fresh);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        OrderTrackingServer.pushOrderUpdate(assignment.getId(),
                                String.format("{\"orderId\":%d,\"status\":%d,\"action\":\"DRIVER_ASSIGNED\",\"driverId\":%d}",
                                        assignment.getId(), assignment.getStatus(), assignment.getDriverId()));
                        metricsService.recordSuccess(orderId, fresh.getId(), attemptCount + 1,
                                System.currentTimeMillis() - startMs);
                    }
                });
                return assignment;
            }
            metricsService.recordFailure(orderId, "no available drivers", attemptCount,
                    System.currentTimeMillis() - startMs);
            throw new BusinessException(ErrorCode.SYSTEM_BUSY, "当前无可用司机，请稍后重试");
        });
    }

    @Override
    public int batchDispatch(List<Long> orderIds) {
        int success = 0;
        List<String> errors = new ArrayList<>();

        for (Long orderId : orderIds) {
            try {
                dispatchWithDriverLock(orderId);
                success++;
            } catch (BusinessException e) {
                errors.add("order " + orderId + ": " + e.getMessage());
                log.warn("批量派单失败: orderId={}, error={}", orderId, e.getMessage());
            }
        }

        log.info("批量派单完成: {}/{} 成功, 失败: {}", success, orderIds.size(), errors.size());
        if (!errors.isEmpty()) {
            log.info("失败详情: {}", String.join("; ", errors));
        }
        return success;
    }

    @Override
    public void heartbeat(Long driverId, BigDecimal lat, BigDecimal lng) {
        driverMapper.update(null, new LambdaUpdateWrapper<Driver>()
                .eq(Driver::getId, driverId)
                .set(Driver::getLat, lat)
                .set(Driver::getLng, lng)
                .set(Driver::getLastActiveTime, LocalDateTime.now()));
    }

    @Override
    public void releaseDriver(Long driverId) {
        transactionTemplate.executeWithoutResult(status -> {
            Driver driver = driverMapper.selectForUpdate(driverId);
            if (driver == null || DriverStatus.BUSY.getCode() != driver.getStatus()) return;
            long active = orderMapper.selectCount(new LambdaQueryWrapper<Order>()
                    .eq(Order::getDriverId, driverId)
                    .in(Order::getStatus, OrderStatus.DRIVER_ASSIGNED.getCode(), OrderStatus.ASSIGNED.getCode(),
                            OrderStatus.ARRIVED.getCode(), OrderStatus.IN_PROGRESS.getCode()));
            if (active != 0) throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR, "司机仍有进行中的订单");
            driver.setStatus(DriverStatus.ONLINE_IDLE.getCode());
            driverMapper.updateById(driver);
        });
    }

    // ── private ──

    /** 找候选司机：仅 ONLINE_IDLE，按 ScoringEngine 排序 */
    private List<Driver> findCandidates(Order order) {
        List<Driver> idleDrivers = driverMapper.selectList(
                new LambdaQueryWrapper<Driver>()
                        .eq(Driver::getVerifyStatus, 1)
                        .eq(Driver::getStatus, DriverStatus.ONLINE_IDLE.getCode())
                        .ge(Driver::getLat, BigDecimal.ZERO));

        var declinedDrivers = orderEventMapper.selectList(new LambdaQueryWrapper<OrderEvent>()
                .eq(OrderEvent::getOrderId, order.getId())
                .eq(OrderEvent::getFromStatus, OrderStatus.DRIVER_ASSIGNED.getCode())
                .eq(OrderEvent::getToStatus, OrderStatus.CREATED.getCode())
                .eq(OrderEvent::getOperatorType, "driver"))
                .stream().map(OrderEvent::getOperatorId).collect(Collectors.toSet());
        final long now = System.currentTimeMillis();

        return idleDrivers.stream()
                .filter(driver -> !declinedDrivers.contains(driver.getId()))
                .sorted(Comparator.<Driver>comparingDouble(d -> {
                    DriverContext ctx = new DriverContext(
                            computeIdleMinutes(d),
                            d.getRejectionCount() != null ? d.getRejectionCount() : 0,
                            now);
                    return -scoringEngine.score(d, order, ctx); // 降序
                }))
                .collect(Collectors.toList());
    }

    private long computeIdleMinutes(Driver d) {
        if (d.getLastActiveTime() == null) return 60; // 无数据默认1h空闲
        return Math.max(0, ChronoUnit.MINUTES.between(d.getLastActiveTime(), LocalDateTime.now()));
    }

    private void assignOrderToDriver(Order order, Driver driver, int attempt) {
        recordEvent(order, OrderStatus.DRIVER_ASSIGNED.getCode(), driver.getId(), "system",
                "派单给 " + driver.getRealName() + " (第" + attempt + "次, score引擎)");
        order.setDriverId(driver.getId());
        order.setStatus(OrderStatus.DRIVER_ASSIGNED.getCode());
        orderMapper.updateById(order);
        driver.setStatus(DriverStatus.ASSIGNMENT_PENDING.getCode());
        driverMapper.updateById(driver);

        notificationService.create(driver.getUserId(),
                "NEW_ORDER", "新订单派送",
                "订单 " + order.getOrderNo() + " 已派送，请及时确认", order.getId());

        log.info("并发派单成功: orderId={}, driverId={}, attempt={}", order.getId(), driver.getId(), attempt);
    }

    private int countAttempts(Long orderId) {
        Long cnt = orderEventMapper.selectCount(
                new LambdaQueryWrapper<OrderEvent>()
                        .eq(OrderEvent::getOrderId, orderId)
                        .eq(OrderEvent::getToStatus, OrderStatus.DRIVER_ASSIGNED.getCode())
                        .eq(OrderEvent::getOperatorType, "system")
                        .likeRight(OrderEvent::getRemark, "派单给 "));
        return cnt != null ? cnt.intValue() : 0;
    }

    private void recordEvent(Order order, int toStatus, Long operatorId, String operatorType, String remark) {
        OrderEvent event = new OrderEvent();
        event.setOrderId(order.getId());
        event.setOrderNo(order.getOrderNo());
        event.setFromStatus(order.getStatus());
        event.setToStatus(toStatus);
        event.setOperatorId(operatorId);
        event.setOperatorType(operatorType);
        event.setRemark(remark);
        event.setEventTime(LocalDateTime.now());
        orderEventMapper.insert(event);
    }

    private OrderVO toVO(Order order, Driver driver) {
        return OrderVO.builder()
                .id(order.getId()).orderNo(order.getOrderNo())
                .userId(order.getUserId())
                .driverId(order.getDriverId())
                .driverName(driver != null ? driver.getRealName() : null)
                .carPlate(driver != null ? driver.getCarPlate() : null)
                .startAddress(order.getStartAddress())
                .endAddress(order.getEndAddress())
                .distance(order.getDistance()).duration(order.getDuration())
                .basePrice(order.getBasePrice()).finalPrice(order.getFinalPrice())
                .status(order.getStatus())
                .statusText(OrderStatus.fromCode(order.getStatus()).getLabel())
                .createTime(order.getCreateTime())
                .build();
    }
}
