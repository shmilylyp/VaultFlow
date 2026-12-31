package com.vaultflow.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.dto.AuthDto;
import com.vaultflow.entity.User;
import com.vaultflow.mail.EmailCodeService;
import com.vaultflow.mapper.UserMapper;
import com.vaultflow.security.JwtUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final EmailCodeService emailCodeService;
    private final SecureRandom random = new SecureRandom();

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtUtil jwtUtil,
                       EmailCodeService emailCodeService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.emailCodeService = emailCodeService;
    }

    /** 邮件通道是否可用。 */
    public boolean isMailEnabled() {
        return emailCodeService.isMailEnabled();
    }

    /** 发送邮箱验证码。 */
    public void sendCode(String email, String clientIp) {
        emailCodeService.sendCode(email, clientIp);
    }

    /** 邮箱注册：邮件通道启用时必须先验证邮箱验证码；注册成功直接签发 JWT。 */
    public synchronized AuthDto.LoginResp register(AuthDto.RegisterReq req) {
        String email = req.getEmail().trim().toLowerCase(Locale.ROOT);
        boolean codeRequired = emailCodeService.isMailEnabled()
                || (req.getCode() != null && !req.getCode().isBlank());
        if (codeRequired) {
            if (req.getCode() == null || req.getCode().isBlank()) throw new IllegalArgumentException("请输入邮箱验证码");
            emailCodeService.verify(email, req.getCode());
        }
        Long emailExists = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getEmail, email));
        if (emailExists != null && emailExists > 0) throw new IllegalArgumentException("该邮箱已注册");

        String username = req.getUsername() == null || req.getUsername().isBlank()
                ? email.substring(0, Math.min(email.indexOf('@'), 32))
                : req.getUsername().trim();
        Long nameExists = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username));
        if (nameExists != null && nameExists > 0) {
            username = username.substring(0, Math.min(username.length(), 48)) + "-" + UUID.randomUUID().toString().substring(0, 6);
        }

        User user = new User();
        user.setId(UUID.randomUUID().toString());
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setEmail(email);
        user.setPlan("FREE");
        user.setPlanType("FREE");
        user.setQuota(3);
        user.setQuotaUsed(0L);
        user.setQuotaTotal(0L);
        userMapper.insert(user);
        return buildLoginResp(user);
    }

    /** 支持邮箱/用户名密码登录，或邮箱验证码登录（新邮箱自动注册）。 */
    public AuthDto.LoginResp login(AuthDto.LoginReq req) {
        String raw = (req.getAccount() != null && !req.getAccount().isBlank())
                ? req.getAccount() : req.getUsername();
        if (raw == null || raw.isBlank()) throw new IllegalArgumentException("请输入邮箱或用户名");
        String account = raw.trim();
        String email = account.toLowerCase(Locale.ROOT);

        if (req.getCode() != null && !req.getCode().isBlank()) {
            return loginByCode(email, req.getCode(), req.getPassword());
        }
        if (req.getPassword() == null || req.getPassword().isBlank()) {
            throw new IllegalArgumentException("请输入密码或邮箱验证码");
        }
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, account)
                .or()
                .eq(User::getEmail, email));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("邮箱/用户名或密码错误");
        }
        return buildLoginResp(user);
    }

    private AuthDto.LoginResp loginByCode(String email, String code, String password) {
        if (!email.matches("^[^\\s@]{1,64}@[^\\s@]{1,255}\\.[^\\s@]{2,}$")) {
            throw new IllegalArgumentException("验证码登录请使用邮箱地址");
        }
        emailCodeService.verify(email, code);
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getEmail, email));
        if (user == null) {
            user = new User();
            user.setId(UUID.randomUUID().toString());
            user.setUsername(email.substring(0, Math.min(email.indexOf('@'), 32)));
            user.setPasswordHash(passwordEncoder.encode(
                    (password != null && !password.isBlank()) ? password : randomPassword()));
            user.setEmail(email);
            user.setPlan("FREE");
            user.setPlanType("FREE");
            user.setQuota(3);
            user.setQuotaUsed(0L);
            user.setQuotaTotal(0L);
            userMapper.insert(user);
        }
        return buildLoginResp(user);
    }

    private String randomPassword() {
        StringBuilder sb = new StringBuilder();
        String alphabet = "abcdefghjkmnpqrstuvwxyzACDEFGHJKLMNPQRSTUVWXY346789";
        for (int i = 0; i < 16; i++) sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return sb.toString();
    }

    private AuthDto.LoginResp buildLoginResp(User user) {
        String token = jwtUtil.generate(user.getId(), user.getUsername());
        AuthDto.LoginResp resp = new AuthDto.LoginResp();
        resp.setToken(token);
        resp.setExpiresIn(jwtUtil.getExpirationMs());
        resp.setUser(toUserVo(user));
        return resp;
    }

    private AuthDto.UserVo toUserVo(User user) {
        AuthDto.UserVo vo = new AuthDto.UserVo();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setEmail(user.getEmail());
        vo.setPlan(user.getPlan());
        vo.setPlanType(user.getPlanType() == null || user.getPlanType().isBlank()
                ? (user.getPlan() == null ? "FREE" : user.getPlan()) : user.getPlanType());
        vo.setExpireAt(user.getExpireAt());
        vo.setQuota(user.getQuota() == null ? 3 : user.getQuota());
        vo.setQuotaUsed(user.getQuotaUsed());
        vo.setQuotaTotal(user.getQuotaTotal());
        return vo;
    }

    /** 查询当前登录用户的个人信息。 */
    public AuthDto.UserVo profile(String userId) {
        User user = requireUser(userId);
        return toUserVo(user);
    }

    /** 更新昵称与/或密码，成功后重新签发 JWT 以同步用户名声明。 */
    public synchronized AuthDto.LoginResp updateProfile(String userId, AuthDto.ProfileUpdateReq req) {
        User user = requireUser(userId);
        boolean changed = false;
        String newName = req.getUsername() == null ? null : req.getUsername().trim();
        if (newName != null && !newName.isEmpty() && !newName.equals(user.getUsername())) {
            Long exists = userMapper.selectCount(new LambdaQueryWrapper<User>()
                    .eq(User::getUsername, newName)
                    .ne(User::getId, userId));
            if (exists != null && exists > 0) throw new IllegalArgumentException("该昵称已被使用");
            user.setUsername(newName);
            changed = true;
        }
        String newPassword = req.getNewPassword();
        if (newPassword != null && !newPassword.isBlank()) {
            if (req.getCurrentPassword() == null || !passwordEncoder.matches(req.getCurrentPassword(), user.getPasswordHash())) {
                throw new IllegalArgumentException("当前密码不正确");
            }
            user.setPasswordHash(passwordEncoder.encode(newPassword));
            changed = true;
        }
        if (!changed) throw new IllegalArgumentException("没有需要更新的内容");
        userMapper.updateById(user);
        return buildLoginResp(user);
    }

    private User requireUser(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null) throw new IllegalArgumentException("用户不存在");
        return user;
    }

    public User currentUser(String userId) {
        return userMapper.selectById(userId);
    }

    /** 配对令牌换正式登录响应（等同登录，供 PairingController 调用）。 */
    public AuthDto.LoginResp issueLoginResp(User user) {
        return buildLoginResp(user);
    }
}
