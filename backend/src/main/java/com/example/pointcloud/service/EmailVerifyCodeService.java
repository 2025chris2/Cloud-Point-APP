package com.example.pointcloud.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class EmailVerifyCodeService {
    private static final Logger log = LoggerFactory.getLogger(EmailVerifyCodeService.class);
    private static final Duration CODE_EXPIRE = Duration.ofMinutes(3);
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);

    private final JavaMailSender mailSender;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentMap<String, CodeEntry> codeCache = new ConcurrentHashMap<>();

    @Value("${spring.mail.username}")
    private String senderEmail;

    public EmailVerifyCodeService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendRegisterCode(String email) {
        sendCode(
                "register",
                email,
                "PointCloud Web - Register Verification",
                "Your register verification code is: %s. The code expires in 3 minutes."
        );
    }

    public void sendChangePasswordCode(String email) {
        sendCode(
                "change-password",
                email,
                "PointCloud Web - Change Password Verification",
                "Your change-password verification code is: %s. The code expires in 3 minutes."
        );
    }

    public void verifyRegisterCode(String email, String code) {
        verifyCode("register", email, code);
    }

    public void verifyChangePasswordCode(String email, String code) {
        verifyCode("change-password", email, code);
    }

    private void sendCode(String type, String email, String subject, String template) {
        String normalizedEmail = normalizeEmail(email);
        String key = buildKey(type, normalizedEmail);

        Instant now = Instant.now();
        CodeEntry existing = codeCache.get(key);
        if (existing != null && now.isBefore(existing.nextAllowedSendAt())) {
            long seconds = Math.max(1, Duration.between(now, existing.nextAllowedSendAt()).toSeconds());
            throw new IllegalArgumentException("Verification code sent too frequently, retry after " + seconds + " seconds");
        }

        String code = String.format(Locale.ROOT, "%06d", secureRandom.nextInt(1_000_000));
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(senderEmail);
        mail.setTo(normalizedEmail);
        mail.setSubject(subject);
        mail.setText(template.formatted(code));
        try {
            mailSender.send(mail);
            log.info("verification email sent: type={}, to={}", type, normalizedEmail);
        } catch (MailException ex) {
            log.error("send verify email failed: type={}, to={}, cause={}", type, normalizedEmail, rootCauseMessage(ex), ex);
            throw new IllegalStateException("Failed to send verification email, please retry later");
        } catch (Exception ex) {
            log.error("send verify email failed: type={}, to={}, cause={}", type, normalizedEmail, rootCauseMessage(ex), ex);
            throw new IllegalStateException("Failed to send verification email, please retry later");
        }

        codeCache.put(key, new CodeEntry(code, now.plus(CODE_EXPIRE), now.plus(SEND_COOLDOWN)));
    }

    private void verifyCode(String type, String email, String code) {
        String normalizedEmail = normalizeEmail(email);
        String normalizedCode = normalizeCode(code);
        String key = buildKey(type, normalizedEmail);

        CodeEntry entry = codeCache.get(key);
        if (entry == null) {
            throw new IllegalArgumentException("Please request a verification code first");
        }

        Instant now = Instant.now();
        if (now.isAfter(entry.expireAt())) {
            codeCache.remove(key, entry);
            throw new IllegalArgumentException("Verification code expired, please request a new one");
        }

        if (!entry.code().equals(normalizedCode)) {
            throw new IllegalArgumentException("Verification code is incorrect");
        }

        codeCache.remove(key, entry);
    }

    private String buildKey(String type, String email) {
        return type + ":" + email.toLowerCase(Locale.ROOT);
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email must not be blank");
        }
        String normalized = email.trim();
        if (normalized.length() > 128) {
            throw new IllegalArgumentException("Email length exceeds limit");
        }
        if (!normalized.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Email format is invalid");
        }
        return normalized;
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Verification code must not be blank");
        }
        String normalized = code.trim();
        if (!normalized.matches("\\d{6}")) {
            throw new IllegalArgumentException("Verification code format is invalid");
        }
        return normalized;
    }

    private String rootCauseMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage();
    }

    private record CodeEntry(String code, Instant expireAt, Instant nextAllowedSendAt) {
    }
}
