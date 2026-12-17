package com.workbench.notes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workbench.notes.dto.AuthDto;
import com.workbench.notes.entity.User;
import com.workbench.notes.mapper.UserMapper;
import com.workbench.notes.security.JwtUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtUtil jwtUtil) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    public void register(AuthDto.RegisterReq req) {
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        if (exists != null && exists > 0) throw new IllegalArgumentException("用户名已存在");
        User user = new User();
        user.setId(UUID.randomUUID().toString());
        user.setUsername(req.getUsername());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setEmail(req.getEmail());
        user.setPlan("FREE");
        user.setQuotaUsed(0L);
        user.setQuotaTotal(0L);
        userMapper.insert(user);
    }

    public AuthDto.LoginResp login(AuthDto.LoginReq req) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("用户名或密码错误");
        }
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
