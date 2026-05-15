package com.example.pointcloud.security;

import com.example.pointcloud.model.PointUser;
import com.example.pointcloud.repository.PointUserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PointUserDetailsService implements UserDetailsService {
    private final PointUserRepository pointUserRepository;

    public PointUserDetailsService(PointUserRepository pointUserRepository) {
        this.pointUserRepository = pointUserRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String account) throws UsernameNotFoundException {
        PointUser user = findByAccount(account);
        if (user == null || Boolean.FALSE.equals(user.getEnabled())) {
            throw new UsernameNotFoundException("账号不存在或已禁用");
        }
        String role = user.getRole() == null || user.getRole().isBlank() ? "USER" : user.getRole().toUpperCase();
        return User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + role)))
                .build();
    }

    public PointUser findByAccount(String account) {
        if (account == null || account.isBlank()) {
            return null;
        }
        String normalized = account.trim();
        if (normalized.contains("@")) {
            PointUser byEmail = pointUserRepository.findByEmailIgnoreCase(normalized).orElse(null);
            if (byEmail != null) {
                return byEmail;
            }
            return pointUserRepository.findByUsernameIgnoreCase(normalized).orElse(null);
        }
        PointUser byUsername = pointUserRepository.findByUsernameIgnoreCase(normalized).orElse(null);
        if (byUsername != null) {
            return byUsername;
        }
        return pointUserRepository.findByEmailIgnoreCase(normalized).orElse(null);
    }
}
