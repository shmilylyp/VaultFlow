package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.dto.AuthDto;
import com.vaultflow.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** 邮件通道是否可用；未配置 SMTP 时前端注册可免验证码。 */
    @GetMapping("/mail-status")
    public ApiResponse<AuthDto.MailStatusVo> mailStatus() {
        AuthDto.MailStatusVo vo = new AuthDto.MailStatusVo();
        vo.setMailEnabled(authService.isMailEnabled());
        return ApiResponse.ok(vo);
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

    /** 当前用户个人信息（需 JWT）。 */
    @GetMapping("/profile")
    public ApiResponse<AuthDto.UserVo> profile(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(authService.profile(userId));
    }

    /** 修改昵称与/或密码，返回新 JWT。 */
    @PutMapping("/profile")
    public ApiResponse<AuthDto.LoginResp> updateProfile(@AuthenticationPrincipal String userId,
                                                        @Valid @RequestBody AuthDto.ProfileUpdateReq req) {
        return ApiResponse.ok(authService.updateProfile(userId, req));
    }
}
