package com.jiangnan.travel;

import com.jiangnan.travel.entity.UserVip;
import com.jiangnan.travel.entity.VipLevel;
import com.jiangnan.travel.mapper.UserVipMapper;
import com.jiangnan.travel.service.VipService;
import com.jiangnan.travel.vo.UserVipVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "jiangnan.websocket.enabled=false")
@Transactional
class VipServiceTest {

    private static final long HISTORICAL_USER_ID = Long.MAX_VALUE - 1;
    private static final BigDecimal DISCOUNT = new BigDecimal("0.85");

    @Autowired
    private VipService vipService;

    @Autowired
    private UserVipMapper userVipMapper;

    private VipLevel level;

    @BeforeEach
    void createVipLevelFixture() {
        level = new VipLevel();
        level.setName("历史会员测试等级");
        level.setLevel(42);
        level.setDiscount(DISCOUNT);
        level.setMonthlyFee(new BigDecimal("29.90"));
        level.setYearlyFee(new BigDecimal("299.00"));
        level.setStatus(1);
        vipService.createLevel(level);
    }

    @Test
    void enabledLevelsRemainVisibleAndAdministratorsCanMaintainThem() {
        assertThat(vipService.listLevels()).extracting(VipLevel::getId).contains(level.getId());

        level.setStatus(0);
        vipService.updateLevel(level.getId(), level);

        assertThat(vipService.listLevels()).extracting(VipLevel::getId).doesNotContain(level.getId());
        assertThat(vipService.listAllLevels()).extracting(VipLevel::getId).contains(level.getId());

        vipService.deleteLevel(level.getId());

        assertThat(vipService.listAllLevels()).extracting(VipLevel::getId).doesNotContain(level.getId());
    }

    @Test
    void existingActiveMembershipStillGivesTheConfiguredDiscount() {
        UserVip membership = seedHistoricalMembership(LocalDateTime.now().plusDays(10));

        UserVipVO current = vipService.getMyVip(HISTORICAL_USER_ID);
        assertThat(current.getId()).isEqualTo(membership.getId());
        assertThat(current.getVipLevel().getId()).isEqualTo(level.getId());
        assertThat(current.getFeeType()).isEqualTo(1);
        assertThat(current.getRemainingDays()).isPositive();
        assertThat(vipService.getVipDiscount(HISTORICAL_USER_ID)).isEqualByComparingTo(DISCOUNT);
    }

    @Test
    void expiredMembershipNoLongerGivesADiscount() {
        seedHistoricalMembership(LocalDateTime.now().minusDays(1));

        assertThat(vipService.getVipDiscount(HISTORICAL_USER_ID)).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(vipService.getMyVip(HISTORICAL_USER_ID).getStatus()).isZero();
    }

    @Test
    void userWithoutMembershipGetsNoDiscount() {
        assertThat(vipService.getVipDiscount(HISTORICAL_USER_ID)).isEqualByComparingTo(BigDecimal.ONE);
    }

    private UserVip seedHistoricalMembership(LocalDateTime endTime) {
        UserVip membership = new UserVip();
        membership.setUserId(HISTORICAL_USER_ID);
        membership.setVipLevelId(level.getId());
        membership.setFeeType(1);
        membership.setStartTime(endTime.minusMonths(12));
        membership.setEndTime(endTime);
        membership.setStatus(1);
        userVipMapper.insert(membership);
        return membership;
    }
}
