package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.entity.Driver;
import com.jiangnan.travel.entity.Order;
import com.jiangnan.travel.enums.OrderStatus;
import com.jiangnan.travel.mapper.DriverMapper;
import com.jiangnan.travel.mapper.OrderMapper;
import com.jiangnan.travel.service.AiAnalysisService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AiAnalysisServiceImpl implements AiAnalysisService {

    private final OrderMapper orderMapper;
    private final DriverMapper driverMapper;

    @Override
    public String analyze() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        LocalDateTime startOfNextDay = startOfDay.plusDays(1);
        long todayOrderCount = orderMapper.selectCount(
                new LambdaQueryWrapper<Order>()
                        .ge(Order::getCreateTime, startOfDay)
                        .lt(Order::getCreateTime, startOfNextDay));

        long onlineDrivers = driverMapper.selectCount(
                new LambdaQueryWrapper<Driver>()
                        .eq(Driver::getStatus, 1));

        BigDecimal completedFare = orderMapper.selectList(
                        new LambdaQueryWrapper<Order>()
                                .select(Order::getFinalPrice)
                                .eq(Order::getStatus, OrderStatus.COMPLETED.getCode())
                                .ge(Order::getEndTime, startOfDay)
                                .lt(Order::getEndTime, startOfNextDay))
                .stream()
                .map(Order::getFinalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return "数据分析完成。今日下单 " + todayOrderCount
                + " 单，活跃司机 " + onlineDrivers
                + " 人，今日完成行程参考费用合计 " + completedFare + " 元。建议关注风控告警情况。";
    }
}
