package com.example.pointcloud.controller;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.model.Task;
import com.example.pointcloud.service.DatasetService;
import com.example.pointcloud.service.ObjectStorageService;
import com.example.pointcloud.service.TaskService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.List;

@RestController
public class DatasetController {
    private final DatasetService datasetService;
    private final TaskService taskService;
    private final ObjectStorageService objectStorageService;

    public DatasetController(DatasetService datasetService, TaskService taskService, ObjectStorageService objectStorageService) {
        this.datasetService = datasetService;
        this.taskService = taskService;
        this.objectStorageService = objectStorageService;
    }

    @GetMapping("/api/v1/projects/{projectId}/datasets")
    public List<Dataset> listByProject(@PathVariable("projectId") long projectId) {
        return datasetService.listByProject(projectId);
    }

    @GetMapping("/api/v1/datasets/{id}")
    public ResponseEntity<Dataset> get(@PathVariable("id") long id) {
        Dataset dataset = datasetService.get(id);
        if (dataset == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dataset);
    }

    @PostMapping("/api/v1/datasets/{id}/process")
    public ResponseEntity<Task> process(@PathVariable("id") long id, @Valid @RequestBody ProcessRequest request) {
        Dataset dataset = datasetService.get(id);
        if (dataset == null) {
            return ResponseEntity.notFound().build();
        }
        Task task = taskService.createTask(id, request.type());
        return ResponseEntity.ok(task);
    }

    @PostMapping("/api/v1/datasets/{id}/potree")
    public ResponseEntity<Task> potree(@PathVariable("id") long id) {
        Task task = taskService.createPotreeTask(id);
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(task);
    }

    @PutMapping("/api/v1/datasets/{id}/preview")
    public ResponseEntity<Dataset> updatePreview(@PathVariable("id") long id, @Valid @RequestBody PreviewRequest request) {
        Dataset dataset = datasetService.updatePreviewKey(id, request.previewKey());
        if (dataset == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dataset);
    }

    @PatchMapping("/api/v1/datasets/{id}")
    public ResponseEntity<Dataset> rename(@PathVariable("id") long id, @Valid @RequestBody RenameRequest request) {
        Dataset dataset = datasetService.rename(id, request.name());
        if (dataset == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dataset);
    }

    @GetMapping("/api/v1/datasets/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable("id") long id) {
        Dataset dataset = datasetService.get(id);
        if (dataset == null) {
            return ResponseEntity.notFound().build();
        }
        Resource resource = objectStorageService.load(dataset.getStorageKey());
        String fileName = resolveFileName(dataset.getStorageKey(), dataset.getName());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }

    @DeleteMapping("/api/v1/datasets/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") long id) {
        boolean removed = datasetService.delete(id);
        if (!removed) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    private String resolveFileName(String storageKey, String fallbackName) {
        try {
            Path path = Path.of(storageKey);
            if (path.getFileName() != null) {
                return path.getFileName().toString();
            }
        } catch (Exception ignored) {
        }
        return fallbackName;
    }

    public record ProcessRequest(@NotBlank String type) {}
    public record PreviewRequest(@NotBlank String previewKey) {}
    public record RenameRequest(@NotBlank String name) {}
}

