package com.example.pointcloud.controller;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.service.UploadService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class UploadController {
    private final UploadService uploadService;

    public UploadController(UploadService uploadService) {
        this.uploadService = uploadService;
    }

    @PostMapping("/api/v1/uploads/init")
    public ResponseEntity<InitResponse> init() {
        String uploadId = uploadService.initUpload();
        return ResponseEntity.ok(new InitResponse(uploadId));
    }

    @PostMapping("/api/v1/uploads/chunk")
    public ResponseEntity<Void> chunk(@RequestParam("uploadId") String uploadId,
                                      @RequestParam("index") int index,
                                      @RequestParam("file") MultipartFile file) {
        uploadService.saveChunk(uploadId, index, file);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/api/v1/uploads/complete")
    public ResponseEntity<Dataset> complete(@Valid @RequestBody CompleteRequest request) {
        Dataset dataset = uploadService.completeUpload(request.uploadId(), request.projectId(), request.fileName());
        return ResponseEntity.ok(dataset);
    }

    public record InitResponse(String uploadId) {}
    public record CompleteRequest(@NotBlank String uploadId, @NotNull Long projectId, @NotBlank String fileName) {}
}
