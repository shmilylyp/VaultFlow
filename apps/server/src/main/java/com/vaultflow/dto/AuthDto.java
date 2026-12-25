package com.vaultflow.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

public class AuthDto {
    @Data
    public static class RegisterReq {
        @NotBlank(message = "请输入邮箱")
        @Email(message = "邮箱格式不正确")
        private String email;
        @NotBlank(message = "请输入密码")
        @Size(min = 6, max = 64, message = "密码长度需为 6~64 位")
        private String password;
        @Size(max = 64, message = "昵称最长 64 个字符")
        private String username;
        /** 邮箱验证码（邮件通道启用时必填） */
        private String code;
    }

    @Data
    public static class LoginReq {
        /** 邮箱或用户名（推荐邮箱） */
        private String account;
        /** 兼容旧客户端的用户名字段 */
        private String username;
        private String password;
        /** 邮箱验证码登录（新邮箱自动注册） */
        private String code;
    }

    @Data
    public static class SendCodeReq {
        @NotBlank(message = "请输入邮箱")
        @Email(message = "邮箱格式不正确")
        private String email;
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
        private String planType;
        private LocalDateTime expireAt;
        /** 权益配额：最大可绑定设备数 */
        private Integer quota;
        private Long quotaUsed;
        private Long quotaTotal;
    }

    /** 邮件通道状态：前端据此决定注册/登录是否需要验证码。 */
    @Data
    public static class MailStatusVo {
        private boolean mailEnabled;
    }

    /** 个人信息修改：昵称与密码可单独或同时更新。 */
    @Data
    public static class ProfileUpdateReq {
        @Size(max = 64, message = "昵称最长 64 个字符")
        private String username;
        private String currentPassword;
        @Size(min = 6, max = 64, message = "新密码长度需为 6~64 位")
        private String newPassword;
    }
}
