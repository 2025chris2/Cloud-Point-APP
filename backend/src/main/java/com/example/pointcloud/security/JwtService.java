package com.example.pointcloud.security;

import com.example.pointcloud.model.PointUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Component
public class JwtService {

    @Value("${app.security.jwt-secret}")
    private String jwtSecret;

    @Value("${app.security.jwt-expire-minutes:10080}")
    private long jwtExpireMinutes;

    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(PointUser user) {
        Instant now = Instant.now();
        Instant expireAt = now.plus(jwtExpireMinutes, ChronoUnit.MINUTES);
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("uid", user.getId())
                .claim("role", user.getRole())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expireAt))
                .signWith(secretKey)
                .compact();
    }

    public Claims parseToken(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (Exception ignored) {
            return null;
        }
    }

    public Instant tokenExpireAt() {
        return Instant.now().plus(jwtExpireMinutes, ChronoUnit.MINUTES);
    }

    public boolean isValid(Claims claims, String username) {
        if (claims == null || username == null) {
            return false;
        }
        Date expiration = claims.getExpiration();
        return username.equalsIgnoreCase(claims.getSubject())
                && expiration != null
                && expiration.after(new Date());
    }
}
