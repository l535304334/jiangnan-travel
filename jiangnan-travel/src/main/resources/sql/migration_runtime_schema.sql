-- 在已选择的项目库中运行。可重复执行，保留既有账单与其他历史记录。
-- 初次初始化和已有项目库均可应用此脚本。

CREATE TABLE IF NOT EXISTS t_bill (
    id              BIGINT          PRIMARY KEY AUTO_INCREMENT  COMMENT '账单ID',
    order_id        BIGINT          NOT NULL                    COMMENT '订单ID',
    user_id         BIGINT          NOT NULL                    COMMENT '用户ID',
    driver_id       BIGINT                                      COMMENT '司机ID',
    distance_fee    DECIMAL(10,2)   DEFAULT 0.00                COMMENT '里程费',
    duration_fee    DECIMAL(10,2)   DEFAULT 0.00                COMMENT '时长费',
    peak_surcharge  DECIMAL(10,2)   DEFAULT 0.00                COMMENT '高峰加价',
    coupon_discount DECIMAL(10,2)   DEFAULT 0.00                COMMENT '优惠券抵扣',
    toll_fee        DECIMAL(8,2)    DEFAULT 0.00                COMMENT '过路费',
    total_amount    DECIMAL(10,2)   NOT NULL                    COMMENT '合计金额',
    create_time     DATETIME        DEFAULT CURRENT_TIMESTAMP   COMMENT '创建时间',
    deleted         TINYINT         NOT NULL DEFAULT 0           COMMENT '逻辑删除',
    update_time     DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_bill_order (order_id),
    INDEX idx_bill_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账单';

SET @add_bill_deleted = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_bill' AND COLUMN_NAME = 'deleted'),
    'DO 0',
    'ALTER TABLE t_bill ADD COLUMN deleted TINYINT NOT NULL DEFAULT 0'
);
PREPARE bill_schema FROM @add_bill_deleted;
EXECUTE bill_schema;
DEALLOCATE PREPARE bill_schema;

SET @add_bill_update_time = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_bill' AND COLUMN_NAME = 'update_time'),
    'DO 0',
    'ALTER TABLE t_bill ADD COLUMN update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP'
);
PREPARE bill_schema FROM @add_bill_update_time;
EXECUTE bill_schema;
DEALLOCATE PREPARE bill_schema;

CREATE TABLE IF NOT EXISTS t_operation_log (
    id            BIGINT        PRIMARY KEY AUTO_INCREMENT,
    user_id       BIGINT        NULL,
    role          VARCHAR(20)   NULL,
    username      VARCHAR(64)   NULL,
    operation     VARCHAR(128)  NOT NULL,
    method        VARCHAR(12)   NULL,
    path          VARCHAR(1024) NULL,
    request_params TEXT        NULL,
    ip            VARCHAR(64)   NULL,
    status        TINYINT       NOT NULL,
    error_msg     VARCHAR(500)  NULL,
    duration_ms   INT           NOT NULL,
    create_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_operation_time (create_time),
    INDEX idx_operation_user_time (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作审计';

CREATE TABLE IF NOT EXISTS t_order_event (
    id              BIGINT          PRIMARY KEY AUTO_INCREMENT  COMMENT '事件ID',
    order_id        BIGINT          NOT NULL                    COMMENT '订单ID',
    order_no        VARCHAR(32)     NOT NULL                    COMMENT '订单编号',
    from_status     TINYINT         NOT NULL                    COMMENT '变更前状态码',
    to_status       TINYINT         NOT NULL                    COMMENT '变更后状态码',
    operator_id     BIGINT          NOT NULL                    COMMENT '操作人ID',
    operator_type   VARCHAR(20)     NOT NULL                    COMMENT 'user/driver/system',
    remark          VARCHAR(255)    DEFAULT ''                  COMMENT '备注',
    event_time      DATETIME        DEFAULT CURRENT_TIMESTAMP   COMMENT '事件时间',
    create_time     DATETIME        DEFAULT CURRENT_TIMESTAMP   COMMENT '记录创建时间',
    INDEX idx_order_event_order (order_id),
    INDEX idx_order_event_time (event_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单状态变更事件';

CREATE TABLE IF NOT EXISTS t_notification (
    id              BIGINT          PRIMARY KEY AUTO_INCREMENT  COMMENT '通知ID',
    user_id         BIGINT          NOT NULL                    COMMENT '接收用户ID',
    type            VARCHAR(32)     NOT NULL                    COMMENT '通知类型 ORDER_CREATED/ORDER_ACCEPTED/ORDER_STARTED/ORDER_COMPLETED/ORDER_CANCELLED/SYSTEM',
    title           VARCHAR(128)    NOT NULL                    COMMENT '通知标题',
    content         VARCHAR(512)    DEFAULT ''                  COMMENT '通知内容',
    related_id      BIGINT                                      COMMENT '关联ID(如订单ID)',
    is_read         TINYINT         DEFAULT 0                   COMMENT '0未读 1已读',
    deleted         TINYINT         DEFAULT 0                   COMMENT '逻辑删除 0未删 1已删',
    create_time     DATETIME        DEFAULT CURRENT_TIMESTAMP   COMMENT '创建时间',
    update_time     DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_user_read (user_id, is_read),
    INDEX idx_user_time (user_id, create_time DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息通知表';

SET @ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_order_event' AND COLUMN_NAME = 'deleted'),
    'DO 0',
    'ALTER TABLE t_order_event ADD COLUMN deleted TINYINT DEFAULT 0'
);
PREPARE runtime_schema FROM @ddl;
EXECUTE runtime_schema;
DEALLOCATE PREPARE runtime_schema;

SET @ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_order_event' AND COLUMN_NAME = 'update_time'),
    'DO 0',
    'ALTER TABLE t_order_event ADD COLUMN update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP'
);
PREPARE runtime_schema FROM @ddl;
EXECUTE runtime_schema;
DEALLOCATE PREPARE runtime_schema;

SET @ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_driver' AND COLUMN_NAME = 'last_active_time'),
    'DO 0',
    'ALTER TABLE t_driver ADD COLUMN last_active_time DATETIME'
);
PREPARE runtime_schema FROM @ddl;
EXECUTE runtime_schema;
DEALLOCATE PREPARE runtime_schema;

SET @ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_driver' AND COLUMN_NAME = 'rejection_count'),
    'DO 0',
    'ALTER TABLE t_driver ADD COLUMN rejection_count INT DEFAULT 0'
);
PREPARE runtime_schema FROM @ddl;
EXECUTE runtime_schema;
DEALLOCATE PREPARE runtime_schema;
