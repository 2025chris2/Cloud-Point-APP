package com.example.pointcloud.controller;

import com.example.pointcloud.model.Task;
import com.example.pointcloud.service.CloudCompareTaskRequest;
import com.example.pointcloud.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class CloudCompareController {
    private final TaskService taskService;

    public CloudCompareController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping("/api/v1/datasets/{id}/cloudcompare")
    public ResponseEntity<Task> run(@PathVariable("id") long id, @Valid @RequestBody CloudCompareTaskRequest request) {
        Task task = taskService.createCloudCompareTask(id, request);
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(task);
    }

    @PostMapping("/api/v1/datasets/{id}/poisson")
    public ResponseEntity<Task> poisson(@PathVariable("id") long id, @Valid @RequestBody PoissonRequest request) {
        Task task = taskService.createPoissonTask(id, new TaskService.PoissonTaskRequest(
                request.outputName(),
                request.cloudFormat(),
                request.meshFormat(),
                request.saveClouds(),
                request.saveMeshes(),
                request.extraArgs()
        ));
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(task);
    }

    public record PoissonRequest(
            String outputName,
            String cloudFormat,
            String meshFormat,
            boolean saveClouds,
            boolean saveMeshes,
            String extraArgs
    ) {}
}

