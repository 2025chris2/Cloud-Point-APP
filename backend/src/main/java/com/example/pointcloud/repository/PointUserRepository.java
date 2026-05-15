package com.example.pointcloud.repository;

import com.example.pointcloud.model.PointUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PointUserRepository extends JpaRepository<PointUser, Long> {
    Optional<PointUser> findByUsernameIgnoreCase(String username);

    Optional<PointUser> findByEmailIgnoreCase(String email);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);
}
