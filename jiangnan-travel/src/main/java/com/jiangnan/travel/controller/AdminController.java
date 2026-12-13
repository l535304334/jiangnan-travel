package com.jiangnan.travel.controller;

import com.jiangnan.travel.common.Result;
import com.jiangnan.travel.security.BrowserSession;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import com.jiangnan.travel.dto.AdminLoginRequest;
import com.jiangnan.travel.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Tag(name = "管理员登录", description = "管理后台登录")
public class AdminController {

    private final AdminService adminService;
    private final BrowserSession browserSession;

    @PostMapping("/login")
    @Operation(summary = "管理员登录", description = "管理后台账号密码登录")
    public Result<?> login(@Valid @RequestBody AdminLoginRequest request,
                           HttpServletRequest httpRequest, HttpServletResponse response) {
        return Result.ok(browserSession.login("admin", () -> adminService.login(request.getUsername(), request.getPassword()), httpRequest, response));
    }
}
