package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.dto.AuthDto;
import com.vaultflow.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** 发送邮箱验证码（借鉴 formbuilder /api/auth/sendcode）。 */
    @PostMapping("/send-code")
    public ApiResponse<Void> sendCode(@Valid @RequestBody AuthDto.SendCodeReq req, HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank()) ip = request.getRemoteAddr();
        else ip = ip.split(",")[0].trim();
        authService.sendCode(req.getEmail(), ip);
        return ApiResponse.ok(null);
    }

    /** 邮箱注册成功即自动登录，返回与登录一致的 JWT。 */
    @PostMapping("/register")
    public ApiResponse<AuthDto.LoginResp> register(@Valid @RequestBody AuthDto.RegisterReq req) {
        return ApiResponse.ok(authService.register(req));
    }

    @PostMapping("/login")
    public ApiResponse<AuthDto.LoginResp> login(@Valid @RequestBody AuthDto.LoginReq req) {
        return ApiResponse.ok(authService.login(req));
    }
}
