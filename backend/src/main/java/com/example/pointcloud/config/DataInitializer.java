package com.example.pointcloud.config;

import com.example.pointcloud.model.Project;
import com.example.pointcloud.model.PointUser;
import com.example.pointcloud.repository.PointUserRepository;
import com.example.pointcloud.repository.ProjectRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {
    private final ProjectRepository projectRepository;
    private final PointUserRepository pointUserRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(ProjectRepository projectRepository,
                           PointUserRepository pointUserRepository,
                           PasswordEncoder passwordEncoder) {
        this.projectRepository = projectRepository;
        this.pointUserRepository = pointUserRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (projectRepository.count() == 0) {
            Project demo = new Project();
            demo.setName("Demo Project");
            demo.setDescription("Sample project for initial UI");
            projectRepository.save(demo);
        }
        if (pointUserRepository.count() == 0) {
            PointUser admin = new PointUser();
            admin.setUsername("admin");
            admin.setEmail("admin@pointcloud.local");
            admin.setPasswordHash(passwordEncoder.encode("123456"));
            admin.setDisplayName("Cloud Operator");
            admin.setRole("ADMIN");
            admin.setEnabled(true);
            pointUserRepository.save(admin);
        }
    }
}
