package com.example.pointcloud.service;

import com.example.pointcloud.model.PointUser;
import com.example.pointcloud.repository.PointUserRepository;
import com.example.pointcloud.security.JwtService;
import com.example.pointcloud.security.PointUserDetailsService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {
    private final PointUserRepository pointUserRepository;
    private final PointUserDetailsService pointUserDetailsService;
    private final EmailVerifyCodeService emailVerifyCodeService;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(PointUserRepository pointUserRepository,
                       PointUserDetailsService pointUserDetailsService,
                       EmailVerifyCodeService emailVerifyCodeService,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.pointUserRepository = pointUserRepository;
        this.pointUserDetailsService = pointUserDetailsService;
        this.emailVerifyCodeService = emailVerifyCodeService;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthPayload register(String username, String email, String password, String displayName, String emailCode) {
        String normalizedUsername = normalizeUsername(username);
        String normalizedEmail = normalizeEmail(email);
        if (pointUserRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw new IllegalArgumentException("用户名已存在");
        }
        if (pointUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("邮箱已存在");
        }
        emailVerifyCodeService.verifyRegisterCode(normalizedEmail, emailCode);

        PointUser user = new PointUser();
        user.setUsername(normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setDisplayName(normalizeDisplayName(displayName, normalizedUsername));
        user.setRole("USER");
        user.setEnabled(true);
        PointUser saved = pointUserRepository.save(user);
        return createPayload(saved);
    }

    public AuthPayload login(String account, String password) {
        String normalizedAccount = normalizeAccount(account);
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(normalizedAccount, password));
        } catch (BadCredentialsException ex) {
            throw new IllegalArgumentException("账号或密码错误");
        } catch (AuthenticationException ex) {
            throw new IllegalArgumentException("登录失败");
        }

        PointUser user = pointUserDetailsService.findByAccount(normalizedAccount);
        if (user == null) {
            throw new IllegalArgumentException("账号不存在");
        }
        return createPayload(user);
    }

    @Transactional
    public AuthPayload changePassword(String account, String oldPassword, String newPassword, String emailCode) {
        PointUser user = pointUserDetailsService.findByAccount(account);
        if (user == null) {
            throw new IllegalArgumentException("账号不存在");
        }
        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("原密码不正确");
        }
        emailVerifyCodeService.verifyChangePasswordCode(user.getEmail(), emailCode);
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("新密码不能与原密码相同");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        PointUser saved = pointUserRepository.save(user);
        return createPayload(saved);
    }

    public String sendRegisterVerifyCode(String email) {
        String normalizedEmail = normalizeEmail(email);
        if (pointUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("邮箱已存在");
        }
        emailVerifyCodeService.sendRegisterCode(normalizedEmail);
        return normalizedEmail;
    }

    public String sendChangePasswordVerifyCode(String account, String email) {
        PointUser user = pointUserDetailsService.findByAccount(account);
        if (user == null) {
            throw new IllegalArgumentException("账号不存在");
        }

        if (email != null && !email.isBlank()) {
            String normalizedEmail = normalizeEmail(email);
            if (!normalizedEmail.equalsIgnoreCase(user.getEmail())) {
                throw new IllegalArgumentException("邮箱与当前登录账号不一致");
            }
        }

        emailVerifyCodeService.sendChangePasswordCode(user.getEmail());
        return user.getEmail();
    }

    public UserProfile getProfile(String account) {
        PointUser user = pointUserDetailsService.findByAccount(account);
        if (user == null) {
            throw new IllegalArgumentException("账号不存在");
        }
        return new UserProfile(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

    public record AuthPayload(
            Long id,
            String username,
            String email,
            String displayName,
            String role,
            String token,
            Instant expiresAt
    ) {
    }

    public record UserProfile(
            Long id,
            String username,
            String email,
            String displayName,
            String role,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    private AuthPayload createPayload(PointUser user) {
        String token = jwtService.generateToken(user);
        return new AuthPayload(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                token,
                jwtService.tokenExpireAt()
        );
    }

    private String normalizeUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("用户名不能为空");
        }
        String normalized = username.trim();
        if (normalized.length() < 3 || normalized.length() > 32) {
            throw new IllegalArgumentException("用户名长度需在 3-32 位之间");
        }
        return normalized;
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("邮箱不能为空");
        }
        String normalized = email.trim();
        if (normalized.length() > 128) {
            throw new IllegalArgumentException("邮箱长度超出限制");
        }
        if (!normalized.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("邮箱格式不正确");
        }
        return normalized;
    }

    private String normalizeDisplayName(String displayName, String fallback) {
        if (displayName == null || displayName.isBlank()) {
            return fallback;
        }
        String normalized = displayName.trim();
        if (normalized.length() > 64) {
            throw new IllegalArgumentException("显示名称长度不能超过 64");
        }
        return normalized;
    }

    private String normalizeAccount(String account) {
        if (account == null || account.isBlank()) {
            throw new IllegalArgumentException("账号不能为空");
        }
        return account.trim();
    }
}
