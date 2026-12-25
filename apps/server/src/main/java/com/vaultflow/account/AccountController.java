package com.vaultflow.account;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 账号注销与隐私数据自主权接口。 */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AccountDeletionService deletionService;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public AccountController(AccountDeletionService deletionService, UserMapper userMapper,
                             PasswordEncoder passwordEncoder) {
        this.deletionService = deletionService;
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    /** 彻底删除账号与全部云端数据；必须输入 DELETE 并校验当前密码。 */
    @DeleteMapping
    public ApiResponse<Map<String, Object>> delete(@AuthenticationPrincipal String userId,
                                                   @RequestBody DeleteReq req) {
        if (req == null || !"DELETE".equals(req.getConfirm())) {
            throw new IllegalArgumentException("请输入 DELETE 确认注销");
        }
        User user = userMapper.selectById(userId);
        if (user == null) throw new IllegalArgumentException("用户不存在");
        if (req.getPassword() == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("密码不正确，无法注销账号");
        }
        return ApiResponse.ok(deletionService.deleteAccount(userId));
    }

    @Data
    public static class DeleteReq {
        private String confirm;
        private String password;
    }
}
