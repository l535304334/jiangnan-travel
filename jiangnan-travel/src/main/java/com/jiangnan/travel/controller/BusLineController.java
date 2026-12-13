package com.jiangnan.travel.controller;

import com.jiangnan.travel.common.Result;
import com.jiangnan.travel.service.BusLineService;
import com.jiangnan.travel.service.BusAgent;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/bus-line")
@RequiredArgsConstructor
@Tag(name = "班线管理", description = "城际班线查询、免支付预订")
public class BusLineController {

    private final BusLineService busLineService;
    private final BusAgent agent;

    @PostMapping("/plan")
    @PreAuthorize("hasRole('USER')")
    @Operation(summary = "按票价、耗时或发车时间推荐直达班次", description = "只读查询，返回查询步骤和余票快照，不锁座")
    public Result<BusAgent.Plan> plan(@Valid @RequestBody BusAgent.Query query) {
        return Result.ok(agent.plan(query));
    }

    @GetMapping("/list")
    @Operation(summary = "班线列表", description = "查询城际班线列表，支持按城市筛选")
    public Result<?> listLines(@RequestParam(required = false) String startCity,
                                @RequestParam(required = false) String endCity) {
        return Result.ok(busLineService.listLines(startCity, endCity));
    }

    @GetMapping("/{id}")
    @Operation(summary = "班线详情", description = "查询班线详情含时刻表")
    public Result<?> lineDetail(@PathVariable Long id, Authentication authentication) {
        Long userId = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_USER".equals(authority.getAuthority()))
                ? (Long) authentication.getPrincipal() : null;
        return Result.ok(busLineService.getLineDetail(id, userId));
    }

    @GetMapping("/reservations")
    @PreAuthorize("hasRole('USER')")
    @Operation(summary = "查看本人近期班次预订")
    public Result<?> reservations(Authentication authentication) {
        return Result.ok(busLineService.reservations((Long) authentication.getPrincipal()));
    }

    @PostMapping({"/reserve", "/purchase"})
    @PreAuthorize("hasRole('USER')")
    @Operation(summary = "免支付预订班次", description = "同一乘客重复预订同一班次会返回同一记录")
    public Result<?> reserve(@RequestBody Map<String, Long> body,
                               Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        Long scheduleId = body.get("scheduleId");
        if (scheduleId == null || scheduleId <= 0) throw new com.jiangnan.travel.common.BusinessException(com.jiangnan.travel.common.ErrorCode.BAD_REQUEST, "班次编号无效");
        return Result.ok(busLineService.reserve(scheduleId, userId));
    }
}
