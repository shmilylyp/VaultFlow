package com.workbench.notes.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

public class AuthDto {
    @Data
    public static class RegisterReq {
        @NotBlank private String username;
        @NotBlank private String password;
        private String email;
    }

    @Data
    public static class LoginReq {
        @NotBlank private String username;
        @NotBlank private String password;
    }

    @Data
    public static class LoginResp {
        private String token;
        private String tokenType = "Bearer";
        private long expiresIn;
        private UserVo user;
    }

    @Data
    public static class UserVo {
        private String id;
        private String username;
        private String email;
        private String plan;
    }
}
