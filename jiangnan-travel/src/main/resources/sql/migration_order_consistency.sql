-- 增量升级。先选中项目数据库，再执行。历史记录保留原值。

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_order' AND COLUMN_NAME = 'idempotent_key'),
    'DO 0', 'ALTER TABLE t_order ADD COLUMN idempotent_key VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NULL');
PREPARE order_schema FROM @ddl;
EXECUTE order_schema;
DEALLOCATE PREPARE order_schema;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_order' AND COLUMN_NAME = 'quote_time_fee'),
    'DO 0', 'ALTER TABLE t_order ADD COLUMN quote_time_fee DECIMAL(10,2) NULL');
PREPARE order_schema FROM @ddl;
EXECUTE order_schema;
DEALLOCATE PREPARE order_schema;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_order' AND COLUMN_NAME = 'quote_vip_discount'),
    'DO 0', 'ALTER TABLE t_order ADD COLUMN quote_vip_discount DECIMAL(10,2) NULL');
PREPARE order_schema FROM @ddl;
EXECUTE order_schema;
DEALLOCATE PREPARE order_schema;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_bill' AND COLUMN_NAME = 'vip_discount'),
    'DO 0', 'ALTER TABLE t_bill ADD COLUMN vip_discount DECIMAL(10,2) DEFAULT 0.00');
PREPARE order_schema FROM @ddl;
EXECUTE order_schema;
DEALLOCATE PREPARE order_schema;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_order' AND INDEX_NAME = 'uq_order_user_request'),
    'DO 0', 'ALTER TABLE t_order ADD UNIQUE INDEX uq_order_user_request(user_id,idempotent_key)');
PREPARE order_schema FROM @ddl;
EXECUTE order_schema;
DEALLOCATE PREPARE order_schema;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_coupon' AND COLUMN_NAME = 'remaining_stock'),
    'DO 0', 'ALTER TABLE t_coupon ADD COLUMN remaining_stock INT UNSIGNED NULL');
PREPARE order_schema FROM @ddl;
EXECUTE order_schema;
DEALLOCATE PREPARE order_schema;

CREATE TABLE IF NOT EXISTS t_bus_reservation (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    schedule_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE INDEX uq_reservation_schedule_user (schedule_id, user_id),
    INDEX idx_reservation_user (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='免支付班次预订';
