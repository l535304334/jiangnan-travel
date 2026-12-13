package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.entity.Bill;
import com.jiangnan.travel.entity.Order;
import com.jiangnan.travel.mapper.BillMapper;
import com.jiangnan.travel.service.BillingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 按下单时保存的报价生成完成账单。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingServiceImpl implements BillingService {

    private final BillMapper billMapper;

    @Override
    public Bill generateBill(Order order) {
        BigDecimal subtotal = amount(order.getBasePrice());
        BigDecimal durationFee = amount(order.getQuoteTimeFee());
        BigDecimal distanceFee = subtotal.subtract(durationFee);
        BigDecimal couponDiscount = amount(order.getCouponDiscount());
        BigDecimal vipDiscount = amount(order.getQuoteVipDiscount());
        BigDecimal tollFee = amount(order.getTollFee());
        BigDecimal factor = order.getSurgeFactor() == null ? BigDecimal.ONE : order.getSurgeFactor();
        BigDecimal peakSurcharge = subtotal.multiply(factor.subtract(BigDecimal.ONE)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = order.getFinalPrice() != null ? order.getFinalPrice()
                : subtotal.add(peakSurcharge).add(tollFee).subtract(couponDiscount).subtract(vipDiscount);
        Bill bill = new Bill();
        bill.setOrderId(order.getId());
        bill.setUserId(order.getUserId());
        bill.setDriverId(order.getDriverId());
        bill.setDistanceFee(distanceFee);
        bill.setDurationFee(durationFee);
        bill.setPeakSurcharge(peakSurcharge);
        bill.setCouponDiscount(couponDiscount);
        bill.setVipDiscount(vipDiscount);
        bill.setTollFee(tollFee);
        bill.setTotalAmount(total);
        billMapper.insert(bill);

        log.info("账单生成: orderId={}, total={}, distanceFee={}, peakSurcharge={}",
                order.getId(), total, distanceFee, peakSurcharge);
        return bill;
    }

    private BigDecimal amount(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    @Override
    public Bill getByOrderId(Long orderId) {
        Bill bill = billMapper.selectOne(
                new LambdaQueryWrapper<Bill>().eq(Bill::getOrderId, orderId));
        if (bill == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账单不存在");
        }
        return bill;
    }
}
