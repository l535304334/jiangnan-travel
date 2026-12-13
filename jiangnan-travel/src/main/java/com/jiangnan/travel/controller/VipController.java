package com.jiangnan.travel.controller;

import com.jiangnan.travel.common.Result;
import com.jiangnan.travel.service.VipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/vip")
@RequiredArgsConstructor
@Tag(name = "VIP会员", description = "浏览VIP等级与查询已有会员权益")
public class VipController {

    private final VipService vipService;

    @GetMapping("/levels")
    @Operation(summary = "VIP等级列表", description = "获取所有启用的VIP等级")
    public Result<?> levels() {
        return Result.ok(vipService.listLevels());
    }

    @GetMapping("/benefits")
    @Operation(summary = "VIP权益", description = "获取VIP权益说明")
    public Result<?> benefits() {
        return Result.ok(vipService.listLevels());
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('USER')")
    @Operation(summary = "我的VIP", description = "获取当前用户的VIP信息")
    public Result<?> myVip(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        return Result.ok(vipService.getMyVip(userId));
    }
}
