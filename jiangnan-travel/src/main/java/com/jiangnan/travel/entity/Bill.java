package com.jiangnan.travel.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 账单 — 订单完成时自动生成。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("t_bill")
public class Bill extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long userId;
    private Long driverId;

    /** 起步费和里程费 */
    private BigDecimal distanceFee;
    /** 时长费 = duration × minutePrice */
    private BigDecimal durationFee;
    /** 高峰加价 */
    private BigDecimal peakSurcharge;
    /** 优惠券抵扣 */
    private BigDecimal couponDiscount;
    private BigDecimal vipDiscount;
    /** 过路费 */
    private BigDecimal tollFee;
    /** 参考费用合计 */
    private BigDecimal totalAmount;
}
