package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.entity.UserVip;
import com.jiangnan.travel.entity.VipLevel;
import com.jiangnan.travel.mapper.UserVipMapper;
import com.jiangnan.travel.mapper.VipLevelMapper;
import com.jiangnan.travel.service.VipService;
import com.jiangnan.travel.vo.UserVipVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VipServiceImpl implements VipService {

    private final VipLevelMapper vipLevelMapper;
    private final UserVipMapper userVipMapper;

    @Override
    public List<VipLevel> listLevels() {
        return vipLevelMapper.selectList(
                new LambdaQueryWrapper<VipLevel>()
                        .eq(VipLevel::getStatus, 1)
                        .orderByAsc(VipLevel::getLevel));
    }

    @Override
    @Transactional
    public UserVipVO getMyVip(Long userId) {
        UserVip userVip = userVipMapper.selectOne(
                new LambdaQueryWrapper<UserVip>()
                        .eq(UserVip::getUserId, userId)
                        .eq(UserVip::getStatus, 1)
                        .orderByDesc(UserVip::getEndTime)
                        .last("LIMIT 1"));

        if (userVip == null) {
            UserVipVO vo = new UserVipVO();
            vo.setStatus(0);
            vo.setRemainingDays(0L);
            return vo;
        }

        // 检查是否过期
        if (userVip.getEndTime().isBefore(LocalDateTime.now())) {
            userVip.setStatus(0);
            userVipMapper.updateById(userVip);

            UserVipVO vo = new UserVipVO();
            vo.setStatus(0);
            vo.setRemainingDays(0L);
            return vo;
        }

        VipLevel level = vipLevelMapper.selectById(userVip.getVipLevelId());

        UserVipVO vo = new UserVipVO();
        vo.setId(userVip.getId());
        vo.setUserId(userVip.getUserId());
        vo.setVipLevel(level);
        vo.setFeeType(userVip.getFeeType());
        vo.setStartTime(userVip.getStartTime());
        vo.setEndTime(userVip.getEndTime());
        vo.setStatus(userVip.getStatus());
        vo.setRemainingDays(ChronoUnit.DAYS.between(LocalDateTime.now(), userVip.getEndTime()));
        return vo;
    }

    @Override
    public List<VipLevel> listAllLevels() {
        return vipLevelMapper.selectList(
                new LambdaQueryWrapper<VipLevel>().orderByAsc(VipLevel::getLevel));
    }

    @Override
    public void createLevel(VipLevel level) {
        level.setId(null);
        vipLevelMapper.insert(level);
    }

    @Override
    public void updateLevel(Long id, VipLevel level) {
        level.setId(id);
        vipLevelMapper.updateById(level);
    }

    @Override
    public void deleteLevel(Long id) {
        vipLevelMapper.deleteById(id);
    }

    @Override
    public BigDecimal getVipDiscount(Long userId) {
        if (userId == null) return BigDecimal.ONE;

        UserVip userVip = userVipMapper.selectOne(
                new LambdaQueryWrapper<UserVip>()
                        .eq(UserVip::getUserId, userId)
                        .eq(UserVip::getStatus, 1)
                        .orderByDesc(UserVip::getEndTime)
                        .last("LIMIT 1"));

        if (userVip == null || userVip.getEndTime().isBefore(LocalDateTime.now())) {
            return BigDecimal.ONE;
        }

        VipLevel level = vipLevelMapper.selectById(userVip.getVipLevelId());
        if (level == null || level.getDiscount() == null) {
            return BigDecimal.ONE;
        }
        return level.getDiscount();
    }
}
