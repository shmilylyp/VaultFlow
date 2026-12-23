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
        AuthDto.UserVo vo = new AuthDto.UserVo();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setEmail(user.getEmail());
        vo.setPlan(user.getPlan());
        resp.setUser(vo);
        return resp;
    }

    public User currentUser(String userId) {
        return userMapper.selectById(userId);
    }
}
