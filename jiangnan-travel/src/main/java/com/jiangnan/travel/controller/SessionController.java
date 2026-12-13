package com.jiangnan.travel.controller;

import com.jiangnan.travel.common.Result;
import com.jiangnan.travel.security.BrowserSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class SessionController {
    private final BrowserSession browserSession;

    @PostMapping("/api/session/logout")
    @Operation(summary = "注销当前角色的会话")
    public Result<?> logout(HttpServletRequest request, HttpServletResponse response) {
        browserSession.revoke(request, response);
        return Result.ok();
    }
}
