package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jiangnan.travel.common.AfterCommit;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.dto.CreateOrderRequest;
import com.jiangnan.travel.entity.*;
import com.jiangnan.travel.entity.RiskAlert;
import com.jiangnan.travel.enums.DriverStatus;
import com.jiangnan.travel.enums.OrderStatus;
import com.jiangnan.travel.mapper.*;
import com.jiangnan.travel.service.BillingService;
import com.jiangnan.travel.service.NotificationService;
import com.jiangnan.travel.service.OrderService;
import com.jiangnan.travel.service.PricingService;
import com.jiangnan.travel.service.RiskAlertService;
import com.jiangnan.travel.vo.DailyOrderStatVO;
import com.jiangnan.travel.vo.OrderVO;
import com.jiangnan.travel.websocket.OrderTrackingServer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private final OrderMapper orderMapper;
    private final CarTypeMapper carTypeMapper;
    private final DriverMapper driverMapper;
    private final ReviewMapper reviewMapper;
    private final UserCouponMapper userCouponMapper;
    private final RiskAlertMapper riskAlertMapper;
    private final PricingService pricingService;
    private final UserMapper userMapper;
    private final NotificationService notificationService;
    private final RiskAlertService riskAlertService;
    private final BillingService billingService;
    private final OrderEventMapper orderEventMapper;

    // ── 状态机辅助 ──

    /** 校验状态流转合法性，不合法直接抛异常。 */
    private void guardTransition(Order order, OrderStatus target) {
        OrderStatus from = OrderStatus.fromCode(order.getStatus());
        if (!target.canTransitionFrom(from)) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR,
                    "非法状态流转: " + from.getLabel() + " → " + target.getLabel());
        }
    }

    /** 记录状态变更事件。 */
    private void recordEvent(Order order, int toStatus, Long operatorId, String operatorType, String remark) {
        OrderEvent event = new OrderEvent();
        event.setOrderId(order.getId());
        event.setOrderNo(order.getOrderNo());
        event.setFromStatus(order.getStatus());
        event.setToStatus(toStatus);
        event.setOperatorId(operatorId);
        event.setOperatorType(operatorType);
        event.setRemark(remark);
        event.setEventTime(java.time.LocalDateTime.now());
        orderEventMapper.insert(event);
    }

    @Override
    @Transactional
    public OrderVO create(CreateOrderRequest request, Long userId) {
        // 固定锁定顺序。对同一乘客串行提交，重试始终能看到已提交的订单。
        if (userMapper.selectForUpdate(userId) == null) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        String key = request.getIdempotentKey();
        if (key != null) {
            Order existing = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                    .eq(Order::getUserId, userId).eq(Order::getIdempotentKey, key));
            if (existing != null) return toVO(existing);
        }

        checkRiskR4(userId, request);
        checkRiskR2(userId);
        var estimate = new com.jiangnan.travel.dto.EstimateRequest();
        estimate.setUserId(userId);
        estimate.setCarTypeId(request.getCarTypeId());
        estimate.setDistance(request.getDistance());
        estimate.setDuration(request.getDuration());
        estimate.setStartAddress(request.getStartAddress());
        estimate.setStartLat(request.getStartLat());
        estimate.setStartLng(request.getStartLng());
        estimate.setEndAddress(request.getEndAddress());
        estimate.setEndLat(request.getEndLat());
        estimate.setEndLng(request.getEndLng());
        estimate.setCouponId(request.getCouponId());

        var quote = pricingService.estimate(estimate);
        if (request.getCouponId() != null && quote.getCouponDiscount().signum() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "优惠券已失效、不可用或未达使用门槛");
        }

        String orderNo = "JN" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setCarTypeId(quote.getCarTypeId());
        order.setStartAddress(request.getStartAddress());
        order.setStartLat(request.getStartLat());
        order.setStartLng(request.getStartLng());
        order.setEndAddress(request.getEndAddress());
        order.setEndLat(request.getEndLat());
        order.setEndLng(request.getEndLng());
        order.setDistance(quote.getDistance());
        order.setDuration(quote.getDuration());
        order.setBasePrice(quote.getBasePrice());
        order.setSurgeFactor(quote.getSurgeFactor());
        order.setCouponDiscount(quote.getCouponDiscount());
        order.setQuoteTimeFee(quote.getPriceDetail().getTimeFee());
        order.setQuoteVipDiscount(quote.getPriceDetail().getVipDiscountAmount());
        order.setFinalPrice(quote.getEstimateTotal());
        order.setTollFee(quote.getPriceDetail().getTollFee());
        order.setIdempotentKey(key);
        order.setStatus(OrderStatus.CREATED.getCode());
        orderMapper.insert(order);

        if (request.getCouponId() != null) {
            int updated = userCouponMapper.update(null, new LambdaUpdateWrapper<UserCoupon>()
                    .eq(UserCoupon::getId, request.getCouponId())
                    .eq(UserCoupon::getUserId, userId)
                    .eq(UserCoupon::getStatus, 0)
                    .gt(UserCoupon::getExpireTime, LocalDateTime.now())
                    .set(UserCoupon::getStatus, 1)
                    .set(UserCoupon::getUseOrderId, order.getId()));
            if (updated != 1) throw new BusinessException(ErrorCode.BAD_REQUEST, "优惠券已失效或已使用");
        }

        notificationService.create(userId, "ORDER_CREATED",
                "订单已创建", "订单 " + orderNo + " 已提交，等待司机接单", order.getId());
        try {
            riskAlertService.checkR1(userId);
            riskAlertService.checkR3(request.getStartLat(), request.getStartLng(),
                    request.getEndLat(), request.getEndLng(), userId);
            riskAlertService.checkR5(userId);
        } catch (RuntimeException e) {
            log.warn("订单风控检查失败 orderId={}", order.getId(), e);
        }
        return toVO(order);
    }

    @Override
    public OrderVO getById(Long orderId, Long userId) {
        Order order = orderMapper.selectById(orderId);
        if (order == null) throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        if (!order.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return toVO(order);
    }

    @Override
    public OrderVO getDriverOrder(Long orderId, Long driverId) {
        Order order = orderMapper.selectById(orderId);
        if (order == null || !driverId.equals(order.getDriverId())) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        return toVO(order);
    }

    @Override
    public List<OrderVO> listByUser(Long userId, Integer status, Integer pageNum, Integer pageSize) {
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId)
                .orderByDesc(Order::getCreateTime);
        if (status != null) {
            wrapper.eq(Order::getStatus, status);
        }
        IPage<Order> page = orderMapper.selectPage(
                new Page<>(pageNum != null ? pageNum : 1, pageSize != null ? pageSize : 10), wrapper);
        return toVOList(page.getRecords());
    }

    @Override
    public long countByUser(Long userId) {
        return orderMapper.selectCount(
                new LambdaQueryWrapper<Order>().eq(Order::getUserId, userId));
    }

    @Override
    public List<OrderVO> listByDriver(Long driverId, Integer status, Integer pageNum, Integer pageSize) {
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .eq(Order::getDriverId, driverId)
                .orderByDesc(Order::getCreateTime);
        if (status != null) {
            wrapper.eq(Order::getStatus, status);
        }
        IPage<Order> page = orderMapper.selectPage(
                new Page<>(pageNum != null ? pageNum : 1, pageSize != null ? pageSize : 10), wrapper);
        return toVOList(page.getRecords());
    }

    @Override
    public List<OrderVO> listActiveByDriver(Long driverId) {
        LambdaQueryWrapper<Order> query = new LambdaQueryWrapper<Order>()
                .eq(Order::getDriverId, driverId)
                .in(Order::getStatus, OrderStatus.DRIVER_ASSIGNED.getCode(), OrderStatus.ASSIGNED.getCode(),
                        OrderStatus.ARRIVED.getCode(), OrderStatus.IN_PROGRESS.getCode())
                .orderByDesc(Order::getCreateTime);
        return toVOList(orderMapper.selectList(query));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long orderId, Long userId, String reason) {
        Order order = orderMapper.selectForUpdate(orderId);
        if (order == null || !order.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        guardTransition(order, OrderStatus.CANCELLED);

        if (order.getDriverId() != null && !OrderStatus.DRIVER_ASSIGNED.canTransitionFrom(OrderStatus.fromCode(order.getStatus()))) {
            Driver driver = driverMapper.selectForUpdate(order.getDriverId());
            if (driver != null && (DriverStatus.BUSY.getCode() == driver.getStatus()
                    || DriverStatus.ASSIGNMENT_PENDING.getCode() == driver.getStatus())) {
                driver.setStatus(DriverStatus.ONLINE_IDLE.getCode());
                driverMapper.updateById(driver);
            }
        }

        recordEvent(order, OrderStatus.CANCELLED.getCode(), userId, "user",
                "用户取消" + (reason != null ? "：" + reason : ""));
        order.setStatus(OrderStatus.CANCELLED.getCode());
        order.setCancelReason(reason);
        order.setCancelTime(LocalDateTime.now());
        orderMapper.updateById(order);

        notificationService.create(order.getUserId(), "ORDER_CANCELLED",
                "订单已取消", "订单 " + order.getOrderNo() + " 已取消" + (reason != null ? "：" + reason : ""), order.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO accept(Long orderId, Long driverId) {
        Order order = orderMapper.selectForUpdate(orderId);
        // 历史拒单可能残留司机 ID，只有待接单状态可以重新绑定。
        if (order == null || !OrderStatus.DRIVER_ASSIGNED.canTransitionFrom(OrderStatus.fromCode(order.getStatus()))) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
        }
        guardTransition(order, OrderStatus.ASSIGNED);
        Driver driver = driverMapper.selectForUpdate(driverId);
        if (driver == null || !Integer.valueOf(1).equals(driver.getVerifyStatus())
                || !DriverStatus.fromCode(driver.getStatus()).canAcceptDispatch()) {
            throw new BusinessException(ErrorCode.DRIVER_OFFLINE);
        }

        recordEvent(order, OrderStatus.ASSIGNED.getCode(), driverId, "driver",
                "司机 " + driver.getRealName() + " 接单");
        order.setDriverId(driverId);
        order.setStatus(OrderStatus.ASSIGNED.getCode());
        order.setAcceptTime(LocalDateTime.now());
        orderMapper.updateById(order);
        driver.setStatus(DriverStatus.BUSY.getCode());
        driverMapper.updateById(driver);

        notificationService.create(order.getUserId(), "ORDER_ACCEPTED",
                "司机已接单", "司机 " + driver.getRealName() + " 已接单，正在前往上车点", orderId);
        AfterCommit.run(() -> OrderTrackingServer.pushOrderUpdate(orderId,
                String.format("{\"orderId\":%d,\"status\":1,\"action\":\"ORDER_ACCEPTED\"}", orderId)));
        return toVO(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO arrive(Long orderId, Long driverId) {
        Order order = checkDriverOrder(orderId, driverId);
        if (order.getStatus() != OrderStatus.ASSIGNED.getCode()) throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
        guardTransition(order, OrderStatus.ARRIVED);
        recordEvent(order, OrderStatus.ARRIVED.getCode(), driverId, "driver", "司机到达上车点");
        order.setStatus(OrderStatus.ARRIVED.getCode());
        order.setArriveTime(LocalDateTime.now());
        orderMapper.updateById(order);

        notificationService.create(order.getUserId(), "ORDER_ARRIVED",
                "司机已到达", "司机已到达上车点，请尽快上车", orderId);
        AfterCommit.run(() -> OrderTrackingServer.pushOrderUpdate(orderId,
                String.format("{\"orderId\":%d,\"status\":2,\"action\":\"ORDER_ARRIVED\"}", orderId)));
        return toVO(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO startTrip(Long orderId, Long driverId) {
        Order order = checkDriverOrder(orderId, driverId);
        if (order.getStatus() != OrderStatus.ARRIVED.getCode()) throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
        guardTransition(order, OrderStatus.IN_PROGRESS);
        recordEvent(order, OrderStatus.IN_PROGRESS.getCode(), driverId, "driver", "行程开始");
        order.setStatus(OrderStatus.IN_PROGRESS.getCode());
        order.setStartTime(LocalDateTime.now());
        orderMapper.updateById(order);

        notificationService.create(order.getUserId(), "ORDER_STARTED",
                "行程已开始", "您的行程已开始，预计 " + (order.getDuration() != null ? (order.getDuration() / 60) + " 分钟" : "即将到达") + " 到达目的地", orderId);
        AfterCommit.run(() -> OrderTrackingServer.pushOrderUpdate(orderId,
                String.format("{\"orderId\":%d,\"status\":3,\"action\":\"ORDER_STARTED\"}", orderId)));
        return toVO(order);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public OrderVO complete(Long orderId, Long driverId) {
        Order order = checkDriverOrder(orderId, driverId);
        if (order.getStatus() != OrderStatus.IN_PROGRESS.getCode()) throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
        guardTransition(order, OrderStatus.COMPLETED);
        recordEvent(order, OrderStatus.COMPLETED.getCode(), driverId, "driver", "行程完成，参考费用 ¥" + order.getFinalPrice());
        order.setStatus(OrderStatus.COMPLETED.getCode());
        order.setEndTime(LocalDateTime.now());
        orderMapper.updateById(order);

        // 自动生成账单
        billingService.generateBill(order);

        // R7 疲劳提醒：行程满 2 小时
        checkRiskR7(order);

        Driver driver = driverMapper.selectForUpdate(driverId);
        if (driver != null) {
            driver.setStatus(DriverStatus.ONLINE_IDLE.getCode());
            driver.setTotalOrders(driver.getTotalOrders() + 1);
            driverMapper.updateById(driver);
        }

        notificationService.create(order.getUserId(), "ORDER_COMPLETED",
                "行程已完成", "订单 " + order.getOrderNo() + " 已完成，参考费用 ¥" + order.getFinalPrice(), order.getId());
        AfterCommit.run(() -> OrderTrackingServer.pushOrderUpdate(orderId,
                String.format("{\"orderId\":%d,\"status\":4,\"action\":\"ORDER_COMPLETED\"}", orderId)));
        return toVO(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void review(Long orderId, Long userId, Integer rating, String tags, String content) {
        Order order = orderMapper.selectForUpdate(orderId);
        if (order == null || !order.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        if (order.getStatus() != 4) throw new BusinessException(ErrorCode.ORDER_STATUS_ERROR);
        if (rating == null || rating < 1 || rating > 5) throw new BusinessException(ErrorCode.BAD_REQUEST);
        if (reviewMapper.exists(new LambdaQueryWrapper<Review>().eq(Review::getOrderId, orderId))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该行程已评价");
        }

        Review review = new Review();
        review.setOrderId(orderId);
        review.setUserId(userId);
        review.setDriverId(order.getDriverId());
        review.setRating(rating);
        review.setTags(tags);
        review.setContent(content);
        reviewMapper.insert(review);

        // 同步更新司机平均评分（DB 聚合，避免加载全量评价到内存）
        Long driverId = order.getDriverId();
        if (driverId != null) {
            var avgResult = reviewMapper.selectMaps(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Review>()
                            .select("COALESCE(AVG(rating),0) as avgRating")
                            .eq("driver_id", driverId));
            BigDecimal avg = avgResult.isEmpty() || avgResult.get(0).get("avgRating") == null
                    ? BigDecimal.ZERO
                    : new BigDecimal(avgResult.get(0).get("avgRating").toString()).setScale(2, RoundingMode.HALF_UP);
            Driver driver = driverMapper.selectById(driverId);
            if (driver != null) {
                driverMapper.update(null, new LambdaUpdateWrapper<Driver>()
                        .eq(Driver::getId, driverId)
                        .set(Driver::getAvgRating, avg));
            }

            // 记录评价事件
            recordEvent(order, order.getStatus(), userId, "user",
                    "用户评价: " + rating + "星" + (content != null && !content.isEmpty() ? " — " + content : ""));
        }
    }

    @Override
    public Page<Order> listOrders(Integer status, int page, int size) {
        Page<Order> orderPage = new Page<>(page, size);
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .orderByDesc(Order::getCreateTime);
        if (status != null) {
            wrapper.eq(Order::getStatus, status);
        }
        return orderMapper.selectPage(orderPage, wrapper);
    }

    @Override
    public Order getOrderById(Long orderId) {
        return orderMapper.selectById(orderId);
    }

    @Override
    public long countTodayOrders() {
        return orderMapper.selectCount(new LambdaQueryWrapper<Order>()
                .apply("DATE(create_time) = CURDATE()"));
    }

    @Override
    public BigDecimal getTodayRevenue() {
        // ponytail: SQL SUM instead of loading all rows into memory
        var result = orderMapper.selectMaps(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Order>()
                        .select("COALESCE(SUM(final_price),0) as total")
                        .eq("status", 4)
                        .apply("DATE(create_time) = CURDATE()"));
        if (result.isEmpty() || result.get(0).get("total") == null) return BigDecimal.ZERO;
        return new BigDecimal(result.get(0).get("total").toString());
    }

    @Override
    public List<DailyOrderStatVO> getLast7DaysStats() {
        return orderMapper.selectDailyOrderStats();
    }

    @Override
    public List<OrderVO> findNearbyOrders(BigDecimal lat, BigDecimal lng, Integer limit) {
        double radius = 0.05; // ~5km
        List<Order> pendingOrders = orderMapper.selectList(
                new LambdaQueryWrapper<Order>()
                        .in(Order::getStatus, OrderStatus.CREATED.getCode(), OrderStatus.PAID.getCode())
                        .ge(Order::getStartLat, lat.subtract(BigDecimal.valueOf(radius)))
                        .le(Order::getStartLat, lat.add(BigDecimal.valueOf(radius)))
                        .ge(Order::getStartLng, lng.subtract(BigDecimal.valueOf(radius)))
                        .le(Order::getStartLng, lng.add(BigDecimal.valueOf(radius))));

        int resultLimit = limit != null && limit > 0 ? Math.min(limit, 50) : 20;
        List<Order> sorted = pendingOrders.stream()
                .sorted(Comparator.comparingDouble(o -> distanceMeters(lat, lng, o.getStartLat(), o.getStartLng())))
                .limit(resultLimit)
                .toList();
        return toVOList(sorted);
    }

    private double distanceMeters(BigDecimal lat1, BigDecimal lng1, BigDecimal lat2, BigDecimal lng2) {
        double dlat = lat1.subtract(lat2).abs().doubleValue();
        double dlng = lng1.subtract(lng2).abs().doubleValue();
        return Math.sqrt(dlat * dlat + dlng * dlng) * 111000;
    }

    /* ---- 风控 ---- */
    /** R4 深夜(23-5)跨城 -> 安全提示 */
    private void checkRiskR4(Long userId, CreateOrderRequest request) {
        LocalDateTime now = LocalDateTime.now();
        int hour = now.getHour();
        if (hour >= 23 || hour < 5) {
            String startCity = extractCity(request.getStartAddress());
            String endCity = extractCity(request.getEndAddress());
            if (startCity != null && endCity != null && !startCity.equals(endCity)) {
                log.info("用户[{}]深夜跨城({}→{})，建议开启安全分享", userId, startCity, endCity);
            }
        }
    }

    /** R2 仅限制新下单，已提交订单仍可按状态机正常取消。 */
    private void checkRiskR2(Long userId) {
        Long cancelCount = orderMapper.selectCount(
                new LambdaQueryWrapper<Order>()
                        .eq(Order::getUserId, userId)
                        .eq(Order::getStatus, OrderStatus.CANCELLED.getCode())
                        .ge(Order::getCancelTime, LocalDateTime.now().minusHours(1)));
        if (cancelCount >= 5) {
            log.warn("用户[{}]1小时取消{}次，触发R2风控禁下单", userId, cancelCount);
            throw new BusinessException(ErrorCode.RISK_ORDER_FREQUENCY);
        }
    }

    /** R7 在完单事务中记录长行程疲劳提醒。 */
    private void checkRiskR7(Order order) {
        if (order.getStartTime() != null) {
            long minutes = java.time.Duration.between(order.getStartTime(), order.getEndTime()).toMinutes();
            if (minutes >= 120) {
                log.warn("订单[{}]行程{}分钟，触发R7疲劳提醒", order.getOrderNo(), minutes);
                RiskAlert alert = new RiskAlert();
                alert.setUserId(order.getUserId());
                alert.setOrderId(order.getId());
                alert.setAlertLevel(2);
                alert.setRuleCode("RISK-FATIGUE-007");
                alert.setTitle("疲劳驾驶提醒");
                alert.setDetail("本次行程持续" + minutes + "分钟，建议司机休息");
                alert.setHandled(0);
                riskAlertMapper.insert(alert);
            }
        }
    }

    private String extractCity(String address) {
        if (address == null) return null;
        if (address.contains("南昌")) return "南昌";
        if (address.contains("赣州")) return "赣州";
        if (address.contains("宁都")) return "宁都";
        if (address.contains("九江")) return "九江";
        if (address.contains("庐山")) return "庐山";
        if (address.contains("井冈山")) return "井冈山";
        if (address.contains("景德镇")) return "景德镇";
        return null;
    }

    /* ---- 辅助 ---- */
    private Order checkDriverOrder(Long orderId, Long driverId) {
        Order order = orderMapper.selectForUpdate(orderId);
        if (order == null || !driverId.equals(order.getDriverId())) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    // ponytail: batch CarType/Driver lookup to avoid N+1 in list methods
    private List<OrderVO> toVOList(List<Order> orders) {
        if (orders.isEmpty()) return List.of();
        var carTypeIds = orders.stream().map(Order::getCarTypeId).filter(Objects::nonNull).distinct().toList();
        var driverIds = orders.stream().map(Order::getDriverId).filter(Objects::nonNull).distinct().toList();
        var carTypeMap = carTypeIds.isEmpty() ? java.util.Collections.<Long, CarType>emptyMap()
                : carTypeMapper.selectBatchIds(carTypeIds).stream()
                        .collect(Collectors.toMap(CarType::getId, c -> c));
        var driverMap = driverIds.isEmpty() ? java.util.Collections.<Long, Driver>emptyMap()
                : driverMapper.selectBatchIds(driverIds).stream()
                        .collect(Collectors.toMap(Driver::getId, d -> d));
        return orders.stream().map(o -> toVO(o, carTypeMap, driverMap)).collect(Collectors.toList());
    }

    private OrderVO toVO(Order order, java.util.Map<Long, CarType> carTypeMap, java.util.Map<Long, Driver> driverMap) {
        CarType ct = carTypeMap.get(order.getCarTypeId());
        Driver d = driverMap.get(order.getDriverId());
        return buildVO(order,
                ct != null ? ct.getName() : "",
                d != null ? d.getRealName() : "",
                d != null ? d.getCarPlate() : "");
    }

    private OrderVO toVO(Order order) {
        String carTypeName = "", driverName = "", carPlate = "";
        if (order.getCarTypeId() != null) {
            CarType ct = carTypeMapper.selectById(order.getCarTypeId());
            if (ct != null) carTypeName = ct.getName();
        }
        if (order.getDriverId() != null) {
            Driver d = driverMapper.selectById(order.getDriverId());
            if (d != null) { driverName = d.getRealName(); carPlate = d.getCarPlate(); }
        }
        return buildVO(order, carTypeName, driverName, carPlate);
    }

    private OrderVO buildVO(Order order, String carTypeName, String driverName, String carPlate) {
        return OrderVO.builder()
                .id(order.getId()).orderNo(order.getOrderNo())
                .userId(order.getUserId()).driverId(order.getDriverId()).carTypeId(order.getCarTypeId())
                .driverName(driverName).carPlate(carPlate)
                .startAddress(order.getStartAddress())
                .startLat(order.getStartLat()).startLng(order.getStartLng())
                .endAddress(order.getEndAddress())
                .endLat(order.getEndLat()).endLng(order.getEndLng())
                .distance(order.getDistance()).duration(order.getDuration())
                .basePrice(order.getBasePrice()).surgeFactor(order.getSurgeFactor())
                .couponDiscount(order.getCouponDiscount()).finalPrice(order.getFinalPrice())
                .tollFee(order.getTollFee()).status(order.getStatus())
                .statusText(OrderStatus.fromCode(order.getStatus()).getLabel())
                .cancelReason(order.getCancelReason())
                .isSafetyShare(order.getIsSafetyShare())
                .carTypeName(carTypeName)
                .createTime(order.getCreateTime()).acceptTime(order.getAcceptTime())
                .arriveTime(order.getArriveTime()).startTime(order.getStartTime())
                .endTime(order.getEndTime()).cancelTime(order.getCancelTime())
                .build();
    }
}
