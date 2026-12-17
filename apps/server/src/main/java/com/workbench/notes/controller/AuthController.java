package com.workbench.notes.controller;

import com.workbench.notes.common.ApiResponse;
import com.workbench.notes.dto.AuthDto;
import com.workbench.notes.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ApiResponse<Void> register(@Valid @RequestBody AuthDto.RegisterReq req) {
        authService.register(req);
        return ApiResponse.ok(null);
    }

    @PostMapping("/login")
    public ApiResponse<AuthDto.LoginResp> login(@Valid @RequestBody AuthDto.LoginReq req) {
        return ApiResponse.ok(authService.login(req));
    }
}
