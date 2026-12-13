package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.entity.Coupon;
import com.jiangnan.travel.entity.UserCoupon;
import com.jiangnan.travel.mapper.CouponMapper;
import com.jiangnan.travel.mapper.UserCouponMapper;
import com.jiangnan.travel.mapper.UserMapper;
import com.jiangnan.travel.service.CouponService;
import com.jiangnan.travel.vo.UserCouponVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponServiceImpl implements CouponService {

    private final CouponMapper couponMapper;
    private final UserCouponMapper userCouponMapper;
    private final UserMapper userMapper;

    @Override
    public List<Coupon> listAvailable() {
        return couponMapper.selectList(
                new LambdaQueryWrapper<Coupon>().eq(Coupon::getStatus, 1)
                        .and(stock -> stock.isNull(Coupon::getRemainingStock).or().gt(Coupon::getRemainingStock, 0)));
    }

    @Override
    public List<UserCouponVO> listUserCoupons(Long userId) {
        List<UserCoupon> list = userCouponMapper.selectList(
                new LambdaQueryWrapper<UserCoupon>()
                        .eq(UserCoupon::getUserId, userId)
                        .orderByDesc(UserCoupon::getCreateTime));
        // ponytail: batch load coupons to avoid N+1
        List<Long> couponIds = list.stream().map(UserCoupon::getCouponId).distinct().toList();
        java.util.Map<Long, Coupon> couponMap = couponIds.isEmpty() ? java.util.Collections.emptyMap()
                : couponMapper.selectBatchIds(couponIds).stream()
                        .collect(java.util.stream.Collectors.toMap(Coupon::getId, c -> c));
        return list.stream().map(uc -> {
            Coupon coupon = couponMap.get(uc.getCouponId());
            return UserCouponVO.builder()
                    .id(uc.getId())
                    .userId(uc.getUserId())
                    .couponId(uc.getCouponId())
                    .status(uc.getStatus())
                    .available(coupon != null && Integer.valueOf(1).equals(coupon.getStatus())
                            && Integer.valueOf(0).equals(uc.getStatus())
                            && uc.getExpireTime() != null && uc.getExpireTime().isAfter(LocalDateTime.now()))
                    .expireTime(uc.getExpireTime())
                    .useOrderId(uc.getUseOrderId())
                    .name(coupon != null ? coupon.getName() : "")
                    .threshold(coupon != null ? coupon.getThreshold() : BigDecimal.ZERO)
                    .discount(coupon != null ? coupon.getDiscount() : BigDecimal.ZERO)
                    .validDays(coupon != null ? coupon.getValidDays() : 0)
                    .build();
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void claim(Long userId, Long couponId) {
        lockUser(userId);
        ErrorCode failure = issueCoupon(userId, couponId);
        if (failure != null) throw new BusinessException(failure);
    }

    @Override
    @Transactional
    public CampaignClaim claimCampaignCoupons(Long userId, List<Long> couponIds) {
        lockUser(userId);
        int issued = 0;
        int already = 0;
        int unavailable = 0;
        for (Long couponId : couponIds.stream().distinct().sorted().toList()) {
            ErrorCode result = issueCoupon(userId, couponId);
            if (result == null) issued++;
            else if (result == ErrorCode.COUPON_ALREADY_CLAIMED) already++;
            else unavailable++;
        }
        return new CampaignClaim(issued, already, unavailable);
    }

    @Override
    @Transactional
    public void grantNewUserCoupons(Long userId) {
        lockUser(userId);
        issueCoupon(userId, 1L);
    }

    private void lockUser(Long userId) {
        if (userMapper.selectForUpdate(userId) == null) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
    }

    private ErrorCode issueCoupon(Long userId, Long couponId) {
        if (userCouponMapper.exists(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getUserId, userId).eq(UserCoupon::getCouponId, couponId))) {
            return ErrorCode.COUPON_ALREADY_CLAIMED;
        }
        Coupon coupon = couponMapper.selectForUpdate(couponId);
        if (coupon == null || !Integer.valueOf(1).equals(coupon.getStatus())
                || coupon.getValidDays() == null || coupon.getValidDays() <= 0) return ErrorCode.NOT_FOUND;
        Integer stock = coupon.getRemainingStock();
        if (stock != null) {
            if (stock == 0) return ErrorCode.COUPON_OUT_OF_STOCK;
            coupon.setRemainingStock(stock - 1);
            couponMapper.updateById(coupon);
        }
        UserCoupon issued = new UserCoupon();
        issued.setUserId(userId);
        issued.setCouponId(couponId);
        issued.setStatus(0);
        issued.setExpireTime(LocalDateTime.now().plusDays(coupon.getValidDays()));
        userCouponMapper.insert(issued);
        return null;
    }
}
