package com.jiangnan.travel.service.impl;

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
import com.jiangnan.travel.service.DriverAssignmentService;
import com.jiangnan.travel.service.NotificationService;
import com.jiangnan.travel.vo.OrderVO;
import com.jiangnan.travel.websocket.OrderTrackingServer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class DriverAssignmentServiceImpl implements DriverAssignmentService {

    private final OrderMapper orderMapper;
    private final DriverMapper driverMapper;
    private final OrderEventMapper orderEventMapper;
    private final NotificationService notificationService;
    private final TransactionTemplate transactionTemplate;

    private final ConcurrentDispatchService dispatchService;

    @Override
    public OrderVO assignDriver(Long orderId) {
        return dispatchService.dispatchWithDriverLock(orderId);
    }

    @Override
    public OrderVO acceptAssignment(Long orderId, Long driverId) {
        OrderVO accepted = transactionTemplate.execute(status -> {
            Order order = requireAssignment(orderId, driverId);
            Driver driver = driverMapper.selectForUpdate(driverId);
            if (driver == null || !Integer.valueOf(1).equals(driver.getVerifyStatus())
                    || (driver.getStatus() != DriverStatus.ASSIGNMENT_PENDING.getCode()
                    && driver.getStatus() != DriverStatus.BUSY.getCode())) {
                throw new BusinessException(ErrorCode.DRIVER_OFFLINE);
            }

            recordEvent(order, OrderStatus.ASSIGNED.getCode(), driverId, "driver", "司机接受派单");
            order.setStatus(OrderStatus.ASSIGNED.getCode());
            order.setAcceptTime(LocalDateTime.now());
            orderMapper.updateById(order);
            driver.setStatus(DriverStatus.BUSY.getCode());
            driverMapper.updateById(driver);

            notificationService.create(order.getUserId(), "ORDER_ACCEPTED",
                    "司机已接单", "司机 " + driver.getRealName() + " 已接单", orderId);
            return toVO(order, driver);
        });
        OrderTrackingServer.pushOrderUpdate(orderId,
                String.format("{\"orderId\":%d,\"status\":1,\"action\":\"ORDER_ACCEPTED\"}", orderId));
        return accepted;
    }

    @Override
    public OrderVO rejectAssignment(Long orderId, Long driverId, String reason) {
        transactionTemplate.executeWithoutResult(status -> {
            Order order = requireAssignment(orderId, driverId);
            Driver driver = driverMapper.selectForUpdate(driverId);
            if (driver != null) {
                driver.setStatus(DriverStatus.ONLINE_IDLE.getCode());
                int rejections = driver.getRejectionCount() == null ? 0 : driver.getRejectionCount();
                driver.setRejectionCount(rejections + 1);
                driverMapper.updateById(driver);
            }

            recordEvent(order, OrderStatus.CREATED.getCode(), driverId, "driver",
                    "司机拒绝派单" + (reason == null ? "" : "：" + reason));
            orderMapper.update(null, new LambdaUpdateWrapper<Order>()
                    .eq(Order::getId, orderId)
                    .set(Order::getStatus, OrderStatus.CREATED.getCode())
                    .set(Order::getDriverId, null));
        });
        try {
            assignDriver(orderId);
        } catch (BusinessException e) {
            log.info("拒单后暂未重新派单，orderId={}, code={}", orderId, e.getCode());
        }
        Order current = orderMapper.selectById(orderId);
        if (current == null) throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        return OrderVO.builder().id(orderId).status(current.getStatus())
                .statusText(OrderStatus.fromCode(current.getStatus()).getLabel()).build();
    }

    private Order requireAssignment(Long orderId, Long driverId) {
        Order order = orderMapper.selectForUpdate(orderId);
        if (order == null || !driverId.equals(order.getDriverId())) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        if (order.getStatus() != OrderStatus.DRIVER_ASSIGNED.getCode()) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
        }
        return order;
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
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .userId(order.getUserId())
                .driverId(order.getDriverId())
                .driverName(driver != null ? driver.getRealName() : null)
                .carPlate(driver != null ? driver.getCarPlate() : null)
                .startAddress(order.getStartAddress())
                .endAddress(order.getEndAddress())
                .distance(order.getDistance())
                .duration(order.getDuration())
                .basePrice(order.getBasePrice())
                .finalPrice(order.getFinalPrice())
                .status(order.getStatus())
                .statusText(OrderStatus.fromCode(order.getStatus()).getLabel())
                .createTime(order.getCreateTime())
                .build();
    }
}
