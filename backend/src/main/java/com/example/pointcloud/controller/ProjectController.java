package com.example.pointcloud.controller;

import com.example.pointcloud.model.Project;
import com.example.pointcloud.repository.ProjectRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class ProjectController {
    private final ProjectRepository projectRepository;

    public ProjectController(ProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    @GetMapping("/api/v1/projects")
    public List<Project> list() {
        return projectRepository.findAll();
    }

    @PostMapping("/api/v1/projects")
    public ResponseEntity<Project> create(@Valid @RequestBody CreateProjectRequest request) {
        Project project = new Project();
        project.setName(request.name());
        project.setDescription(request.description());
        project = projectRepository.save(project);
        return ResponseEntity.ok(project);
    }

    public record CreateProjectRequest(@NotBlank String name, String description) {}
}
