package com.jiangnan.travel.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.entity.Driver;
import com.jiangnan.travel.mapper.AdminMapper;
import com.jiangnan.travel.mapper.DriverMapper;
import com.jiangnan.travel.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AccountState {
    private final UserMapper users;
    private final DriverMapper drivers;
    private final AdminMapper admins;

    public boolean active(Long userId, String role) {
        if ("ADMIN".equals(role)) {
            var admin = admins.selectById(userId);
            return admin != null && Integer.valueOf(1).equals(admin.getStatus());
        }
        var user = users.selectById(userId);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) return false;
        if ("USER".equals(role)) return true;
        return "DRIVER".equals(role) && drivers.exists(new LambdaQueryWrapper<Driver>()
                .eq(Driver::getUserId, userId).eq(Driver::getVerifyStatus, 1));
    }
}
