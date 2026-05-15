package com.example.pointcloud.controller;

import com.example.pointcloud.security.EndpointRateLimiter;
import com.example.pointcloud.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Validated
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;
    private final EndpointRateLimiter endpointRateLimiter;

    private static final int ASK_CODE_MAX_HITS = 6;
    private static final Duration ASK_CODE_WINDOW = Duration.ofMinutes(10);
    private static final int LOGIN_MAX_HITS = 10;
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(5);
    private static final int CHANGE_PASSWORD_MAX_HITS = 6;
    private static final Duration CHANGE_PASSWORD_WINDOW = Duration.ofMinutes(15);

    public AuthController(AuthService authService, EndpointRateLimiter endpointRateLimiter) {
        this.authService = authService;
        this.endpointRateLimiter = endpointRateLimiter;
    }

    @GetMapping("/ask-code")
    public ResponseEntity<Map<String, String>> askVerifyCode(
            @RequestParam(value = "email", required = false) String email,
            @RequestParam("type") @Pattern(regexp = "register|change-password", message = "验证码类型不正确") String type,
            Authentication authentication,
            HttpServletRequest request
    ) {
        String clientIp = endpointRateLimiter.resolveClientIp(request);

        if ("register".equals(type)) {
            endpointRateLimiter.check("auth:ask-code:register", clientIp, email, ASK_CODE_MAX_HITS, ASK_CODE_WINDOW);
            String target = authService.sendRegisterVerifyCode(email);
            return ResponseEntity.ok(Map.of("message", "验证码已发送到邮箱: " + maskEmail(target)));
        }

        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new IllegalArgumentException("未登录");
        }

        endpointRateLimiter.check(
                "auth:ask-code:change-password",
                clientIp,
                authentication.getName(),
                ASK_CODE_MAX_HITS,
                ASK_CODE_WINDOW
        );
        String target = authService.sendChangePasswordVerifyCode(authentication.getName(), email);
        return ResponseEntity.ok(Map.of("message", "验证码已发送到当前账号邮箱: " + maskEmail(target)));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String clientIp = endpointRateLimiter.resolveClientIp(httpRequest);
        endpointRateLimiter.check("auth:login", clientIp, request.account(), LOGIN_MAX_HITS, LOGIN_WINDOW);

        AuthService.AuthPayload payload = authService.login(request.account(), request.password());
        return ResponseEntity.ok(toAuthResponse(payload));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthService.AuthPayload payload = authService.register(
                request.username(),
                request.email(),
                request.password(),
                request.displayName(),
                request.emailCode()
        );
        return ResponseEntity.ok(toAuthResponse(payload));
    }

    @PostMapping("/change-password")
    public ResponseEntity<AuthResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new IllegalArgumentException("未登录");
        }

        String clientIp = endpointRateLimiter.resolveClientIp(httpRequest);
        endpointRateLimiter.check(
                "auth:change-password",
                clientIp,
                authentication.getName(),
                CHANGE_PASSWORD_MAX_HITS,
                CHANGE_PASSWORD_WINDOW
        );

        AuthService.AuthPayload payload = authService.changePassword(
                authentication.getName(),
                request.oldPassword(),
                request.newPassword(),
                request.emailCode()
        );
        return ResponseEntity.ok(toAuthResponse(payload));
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> me(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new IllegalArgumentException("未登录");
        }
        AuthService.UserProfile profile = authService.getProfile(authentication.getName());
        return ResponseEntity.ok(new UserProfileResponse(
                profile.id(),
                profile.username(),
                profile.email(),
                profile.displayName(),
                profile.role(),
                profile.createdAt(),
                profile.updatedAt()
        ));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout() {
        return ResponseEntity.ok(Map.of("message", "已退出登录"));
    }

    private AuthResponse toAuthResponse(AuthService.AuthPayload payload) {
        return new AuthResponse(
                payload.id(),
                payload.username(),
                payload.email(),
                payload.displayName(),
                payload.role(),
                payload.token(),
                "Bearer",
                payload.expiresAt()
        );
    }

    public record LoginRequest(
            @NotBlank(message = "账号不能为空")
            String account,
            @NotBlank(message = "密码不能为空")
            String password
    ) {
    }

    public record RegisterRequest(
            @NotBlank(message = "用户名不能为空")
            @Size(min = 3, max = 32, message = "用户名长度需在 3-32 位之间")
            String username,
            @NotBlank(message = "邮箱不能为空")
            @Email(message = "邮箱格式不正确")
            String email,
            @NotBlank(message = "密码不能为空")
            @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间")
            String password,
            @Size(max = 64, message = "显示名称长度不能超过 64")
            String displayName,
            @NotBlank(message = "验证码不能为空")
            @Size(min = 6, max = 6, message = "验证码格式不正确")
            String emailCode
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "原密码不能为空")
            String oldPassword,
            @NotBlank(message = "新密码不能为空")
            @Size(min = 6, max = 64, message = "新密码长度需在 6-64 位之间")
            String newPassword,
            @NotBlank(message = "验证码不能为空")
            @Size(min = 6, max = 6, message = "验证码格式不正确")
            String emailCode
    ) {
    }

    public record AuthResponse(
            Long id,
            String username,
            String email,
            String displayName,
            String role,
            String token,
            String tokenType,
            Instant expiresAt
    ) {
    }

    public record UserProfileResponse(
            Long id,
            String username,
            String email,
            String displayName,
            String role,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }
        String trimmed = email.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0 || atIndex >= trimmed.length() - 1) {
            return "***";
        }
        String local = trimmed.substring(0, atIndex);
        String domain = trimmed.substring(atIndex + 1);
        String localMasked = local.length() <= 2
                ? local.charAt(0) + "*"
                : local.substring(0, 2) + "***";
        return localMasked + "@" + domain;
    }
}