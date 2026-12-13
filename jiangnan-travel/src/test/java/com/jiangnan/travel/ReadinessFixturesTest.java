package com.jiangnan.travel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.net.URI;
import javax.sql.DataSource;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@SpringBootTest(properties = "jiangnan.websocket.enabled=false")
@EnabledIfEnvironmentVariable(named = "JIANGNAN_FIXTURE_ENV_FILE", matches = ".+")
class ReadinessFixturesTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired DataSource dataSource;
    private final SecureRandom random = new SecureRandom();

    @Test
    void prepareFixtures() throws Exception {
        String database = jdbc.queryForObject("select database()", String.class);
        String jdbcUrl;
        try (var connection = dataSource.getConnection()) {
            jdbcUrl = connection.getMetaData().getURL();
        }
        URI target = URI.create(jdbcUrl.substring("jdbc:".length()));
        if (!"mysql".equals(target.getScheme()) || !"127.0.0.1".equals(target.getHost())
                || database == null || !database.matches("qa_[a-z0-9_]+")
                || !database.equals(System.getenv("DB_NAME"))
                || target.getPort() != Integer.parseInt(System.getenv("DB_PORT"))) {
            throw new IllegalStateException("Fixture writer requires an explicit disposable qa_ database on loopback");
        }
        Path output = Path.of(System.getenv("JIANGNAN_FIXTURE_ENV_FILE"));
        if (!output.isAbsolute() || Files.exists(output)) {
            throw new IllegalStateException("Fixture output requires a new absolute file path");
        }

        String password = randomHex(20);
        String hash = encoder.encode(password);
        String passenger = createUser("验收乘客", hash);
        String other = createUser("独立验收乘客", hash);
        String orderPassenger = createUser("下单验收乘客", hash);
        String cancelPassenger = createUser("取消流程乘客", hash);
        String driver = createUser("验收司机", hash);
        String second = createUser("独立验收司机", hash);
        createDriver(driver, "验收司机", "QA-A");
        createDriver(second, "独立验收司机", "QA-B");
        String admin = "qa_" + randomHex(8);
        jdbc.update("INSERT INTO t_admin(username,password,real_name,role,status) VALUES(?,?,?,'super_admin',1)",
                admin, hash, "验收管理员");
        jdbc.update("""
                INSERT INTO t_user_vip(user_id,vip_level_id,start_time,end_time,status)
                SELECT id,2,NOW(),DATE_ADD(NOW(), INTERVAL 1 DAY),1 FROM t_user WHERE phone=?
                """, passenger);

        long passengerId = key("SELECT id FROM t_user WHERE phone=?", passenger);
        jdbc.update("INSERT INTO t_order(order_no,user_id,start_address,end_address,status,final_price) VALUES(?,?,?, ?,4,23.50)",
                admin, passengerId, "历史起点", "历史终点");
        long orderId = key("SELECT id FROM t_order WHERE order_no=?", admin);
        jdbc.update("INSERT INTO t_invoice(user_id,order_id,invoice_no,title,amount,status) VALUES(?,?,?,?,23.50,1)",
                passengerId, orderId, admin, "历史发票验收");

        long limitedCoupon = createCoupon(admin + "_limited", 1);
        long validTemplate = createCoupon(admin + "_valid", 0);
        jdbc.update("""
                INSERT INTO t_user_coupon(user_id,coupon_id,expire_time,status)
                SELECT id,?,DATE_ADD(NOW(), INTERVAL 1 DAY),0 FROM t_user WHERE phone=?
                """, validTemplate, orderPassenger);
        long expiredTemplate = createCoupon(admin + "_expired", 1);
        jdbc.update("""
                INSERT INTO t_user_coupon(user_id,coupon_id,expire_time,status)
                VALUES(?,?,DATE_SUB(NOW(),INTERVAL 1 DAY),0)
                """, passengerId, expiredTemplate);
        long expiredCoupon = key("SELECT id FROM t_user_coupon WHERE coupon_id=?", expiredTemplate);
        long campaignCoupon = createCoupon(admin + "_campaign", 4);
        jdbc.update("""
                INSERT INTO t_campaign(name,start_time,end_time,status)
                VALUES(?,DATE_SUB(NOW(),INTERVAL 1 DAY),DATE_ADD(NOW(),INTERVAL 1 DAY),1)
                """, admin);
        long campaign = key("SELECT id FROM t_campaign WHERE name=?", admin);
        jdbc.update("INSERT INTO t_campaign_coupon(campaign_id,coupon_id) VALUES(?,?)", campaign, campaignCoupon);

        jdbc.update("INSERT INTO t_bus_line(line_name,start_city,end_city,duration,price,status) VALUES(?,?,?,60,25,1)",
                admin, "南昌", "九江");
        long line = key("SELECT id FROM t_bus_line WHERE line_name=?", admin);
        jdbc.update("""
                INSERT INTO t_bus_schedule(line_id,depart_time,arrive_time,ticket_count,remaining,status)
                VALUES(?,'08:00:00','09:00:00',1,1,1)
                """, line);
        long schedule = key("SELECT id FROM t_bus_schedule WHERE line_id=?", line);

        Files.write(output, List.of(
                "JIANGNAN_E2E_USER_PHONE=" + passenger, "JIANGNAN_E2E_USER_PASSWORD=" + password,
                "JIANGNAN_E2E_OTHER_PHONE=" + other, "JIANGNAN_E2E_DRIVER_PHONE=" + driver,
                "JIANGNAN_E2E_SECOND_DRIVER_PHONE=" + second, "JIANGNAN_E2E_DRIVER_PASSWORD=" + password,
                "JIANGNAN_E2E_ADMIN_USERNAME=" + admin, "JIANGNAN_E2E_ADMIN_PASSWORD=" + password,
                "JIANGNAN_TEST_PASSENGER=" + passenger, "JIANGNAN_TEST_OTHER_PASSENGER=" + other,
                "JIANGNAN_TEST_ORDER_PASSENGER=" + orderPassenger,
                "JIANGNAN_TEST_CANCEL_FLOW=" + cancelPassenger,
                "JIANGNAN_TEST_CANCEL_PASSENGER=" + createUser("取消次数验收", hash),
                "JIANGNAN_TEST_RISK_R1=" + createUser("频率验收", hash),
                "JIANGNAN_TEST_RISK_R2=" + createUser("取消限制验收", hash),
                "JIANGNAN_TEST_RISK_R3=" + createUser("路线验收", hash),
                "JIANGNAN_TEST_DRIVER=" + driver, "JIANGNAN_TEST_DRIVER_PASSWORD=" + password,
                "JIANGNAN_TEST_DISPATCH_DRIVERS=" + driver + "," + second,
                "JIANGNAN_TEST_PASSWORD=" + password,
                "JIANGNAN_TEST_ADMIN=" + admin, "JIANGNAN_TEST_ADMIN_PASSWORD=" + password,
                "JIANGNAN_TEST_LIMITED_COUPON=" + limitedCoupon, "JIANGNAN_TEST_EXPIRED_COUPON=" + expiredCoupon,
                "JIANGNAN_TEST_COUPON_CAMPAIGN=" + campaign, "JIANGNAN_TEST_CAMPAIGN_COUPON=" + campaignCoupon,
                "JIANGNAN_TEST_BUS_LINE=" + line, "JIANGNAN_TEST_BUS_SCHEDULE=" + schedule),
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private long key(String sql, Object value) {
        return java.util.Objects.requireNonNull(jdbc.queryForObject(sql, Long.class, value));
    }

    private long createCoupon(String name, int stock) {
        jdbc.update("INSERT INTO t_coupon(name,threshold,discount,valid_days,status,remaining_stock) VALUES(?,1,2,5,1,?)",
                name, stock);
        return key("SELECT id FROM t_coupon WHERE name=?", name);
    }

    private String createUser(String name, String hash) {
        String phone = "139" + String.format(Locale.ROOT, "%08d", random.nextInt(100_000_000));
        jdbc.update("INSERT INTO t_user(phone,password,nickname,status) VALUES(?,?,?,1)", phone, hash, name);
        return phone;
    }

    private void createDriver(String phone, String name, String plate) {
        jdbc.update("""
                INSERT INTO t_driver(user_id,real_name,car_plate,car_type_id,status,verify_status,lat,lng)
                SELECT id,?,?,1,1,1,28.682,115.858 FROM t_user WHERE phone=?
                """, name, plate, phone);
    }

    private String randomHex(int bytes) {
        byte[] value = new byte[bytes];
        random.nextBytes(value);
        return HexFormat.of().formatHex(value);
    }
}
