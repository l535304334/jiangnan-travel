package com.jiangnan.travel;

import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.dto.CreateOrderRequest;
import com.jiangnan.travel.dto.RegisterRequest;
import com.jiangnan.travel.service.OrderService;
import com.jiangnan.travel.service.UserService;
import com.jiangnan.travel.vo.LoginVO;
import com.jiangnan.travel.vo.OrderVO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "jiangnan.websocket.enabled=false")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OrderServiceTest {

    @Autowired
    private OrderService orderService;

    @org.springframework.boot.test.mock.mockito.MockBean
    private com.jiangnan.travel.service.SmsGateway smsGateway;

    @org.junit.jupiter.api.BeforeEach
    void configureSmsFixture() {
        org.mockito.Mockito.when(smsGateway.available()).thenReturn(true);
    }

    @Autowired
    private UserService userService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private static final String SMS_PREFIX = "sms:code:";
    private static final String TEST_PHONE = String.format("13988%06d", (System.currentTimeMillis() + 10000) % 1_000_000);
    private static Long userId;
    private static Long orderId;

    @Test
    @Order(1)
    @DisplayName("准备测试用户 - 发送验证码")
    void testSendCode() {
        redisTemplate.delete(SMS_PREFIX + "rate:" + TEST_PHONE);
        userService.sendCode(TEST_PHONE);
        String code = redisTemplate.opsForValue().get(SMS_PREFIX + TEST_PHONE);
        assertNotNull(code, "验证码不应为空");
        assertEquals(6, code.length(), "验证码应为6位");
    }

    @Test
    @Order(2)
    @DisplayName("准备测试用户 - 注册")
    void testRegister() {
        String code = redisTemplate.opsForValue().get(SMS_PREFIX + TEST_PHONE);
        assertNotNull(code);

        RegisterRequest req = new RegisterRequest();
        req.setPhone(TEST_PHONE);
        req.setCode(code);
        req.setPassword("123456");
        req.setNickname("订单测试用户");
        LoginVO result = userService.register(req);
        assertNotNull(result.getToken(), "注册应返回Token");
        assertEquals(TEST_PHONE, result.getPhone());
        assertNotNull(result.getUserId(), "注册应返回用户ID");
        userId = result.getUserId();
    }

    @Test
    @Order(3)
    @DisplayName("创建订单")
    void testCreateOrder() {
        assertNotNull(userId, "用户ID不应为空");

        OrderVO vo = orderService.create(trip(), userId);
        assertNotNull(vo, "订单不应为空");
        assertNotNull(vo.getId(), "订单ID不应为空");
        assertNotNull(vo.getOrderNo(), "订单编号不应为空");
        assertEquals(0, vo.getStatus(), "新创建订单状态应为0（待接单）");
        assertEquals("江南大学东门", vo.getStartAddress());
        assertEquals("无锡火车站", vo.getEndAddress());
        assertEquals(userId, vo.getUserId());
        orderId = vo.getId();
    }

    private CreateOrderRequest trip() {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setStartAddress("江南大学东门");
        req.setStartLat(new BigDecimal("31.2304"));
        req.setStartLng(new BigDecimal("121.4737"));
        req.setEndAddress("无锡火车站");
        req.setEndLat(new BigDecimal("31.2504"));
        req.setEndLng(new BigDecimal("121.4937"));
        req.setDistance(5000);
        req.setDuration(600);
        req.setCarTypeId(1L);

        return req;
    }

    @Test
    @Order(4)
    @DisplayName("查询订单列表")
    void testListOrders() {
        List<OrderVO> orders = orderService.listByUser(userId, null, 1, 50);
        assertNotNull(orders, "订单列表不应为空");
        assertFalse(orders.isEmpty(), "订单列表不应为空");
        assertTrue(orders.stream().anyMatch(o -> o.getId().equals(orderId)),
                "列表应包含刚创建的订单");
    }

    @Test
    @Order(5)
    @DisplayName("查询订单详情")
    void testGetOrderDetail() {
        assertNotNull(orderId);
        OrderVO vo = orderService.getById(orderId, userId);
        assertNotNull(vo, "订单详情不应为空");
        assertEquals(orderId, vo.getId());
        assertEquals("江南大学东门", vo.getStartAddress());
        assertEquals(0, vo.getStatus(), "订单状态应为待接单");
    }

    @Test
    @Order(6)
    @DisplayName("取消订单")
    void testCancelOrder() {
        assertNotNull(orderId);
        String reason = "行程变更";
        orderService.cancel(orderId, userId, reason);

        OrderVO vo = orderService.getById(orderId, userId);
        assertEquals(5, vo.getStatus(), "取消后订单状态应为5（已取消）");
        assertEquals(reason, vo.getCancelReason(), "取消原因应匹配");
    }

    @Test
    @Order(7)
    @DisplayName("查询行程分享")
    void testShareOrder() {
        // 验证 cancelafter flow - 已取消的订单不应出现在待接单列表中
        List<OrderVO> pendingOrders = orderService.listByUser(userId, 0, 1, 50);
        assertTrue(pendingOrders.stream().noneMatch(o -> o.getId().equals(orderId)),
                "已取消的订单不应出现在待接单列表中");
    }

    @Test
    @Order(8)
    @DisplayName("重复取消应抛出异常")
    void testDuplicateCancel() {
        assertNotNull(orderId);
        BusinessException failure = assertThrows(BusinessException.class,
                () -> orderService.cancel(orderId, userId, "再次取消"));
        assertEquals(ErrorCode.ORDER_STATUS_ERROR.getCode(), failure.getCode());
    }

    @Test
    @Order(9)
    @Transactional
    @DisplayName("R2 按取消时刻计数，早前创建的订单也计入最近一小时")
    void recentCancellationOfOlderOrderCounts(@Autowired JdbcTemplate jdbc) {
        jdbc.update("UPDATE t_order SET create_time=DATE_SUB(NOW(), INTERVAL 2 HOUR) WHERE id=?", orderId);
        cancelFourMoreOrders();
        BusinessException failure = assertThrows(BusinessException.class, () -> orderService.create(trip(), userId));
        assertEquals(ErrorCode.RISK_ORDER_FREQUENCY.getCode(), failure.getCode());
    }

    @Test
    @Order(10)
    @Transactional
    @DisplayName("R2 限制新下单时仍可取消已有订单")
    void canCancelExistingOrderAtLimit() {
        Long pending = orderService.create(trip(), userId).getId();
        cancelFourMoreOrders();
        orderService.cancel(pending, userId, "已有行程取消");
        assertEquals(5, orderService.getById(pending, userId).getStatus());
    }

    @Test
    @Order(11)
    @Transactional
    @DisplayName("长行程完成后生成疲劳提醒、账单并释放司机")
    void longTripCompletesWithFatigueAlert(@Autowired JdbcTemplate jdbc) {
        jdbc.update("INSERT INTO t_driver(real_name, status, verify_status) VALUES('长途验收司机', 1, 1)");
        Long driver = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        Long id = orderService.create(trip(), userId).getId();
        orderService.accept(id, driver);
        orderService.arrive(id, driver);
        orderService.startTrip(id, driver);
        jdbc.update("UPDATE t_order SET start_time=? WHERE id=?", java.time.LocalDateTime.now().minusMinutes(121), id);

        assertEquals(4, orderService.complete(id, driver).getStatus());
        assertEquals(1, jdbc.queryForObject("SELECT status FROM t_driver WHERE id=?", Integer.class, driver));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM t_bill WHERE order_id=?", Integer.class, id));
        assertEquals("疲劳驾驶提醒", jdbc.queryForObject(
                "SELECT title FROM t_risk_alert WHERE order_id=? AND rule_code='RISK-FATIGUE-007'", String.class, id));
    }

    // 第 6 步已取消一单。本组测试在独立事务中补足至五单并自动回滚。
    private void cancelFourMoreOrders() {
        for (int i = 0; i < 4; i++) {
            orderService.cancel(orderService.create(trip(), userId).getId(), userId, "频率测试");
        }
    }
}
