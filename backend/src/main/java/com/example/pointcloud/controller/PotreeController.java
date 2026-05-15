package com.example.pointcloud.controller;

import com.example.pointcloud.service.StorageService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.file.Files;
import java.nio.file.Path;

@RestController
public class PotreeController {
    private final StorageService storageService;

    public PotreeController(StorageService storageService) {
        this.storageService = storageService;
    }

    @GetMapping("/api/v1/potree/{datasetId}/**")
    public ResponseEntity<Resource> get(@PathVariable("datasetId") long datasetId, HttpServletRequest request) {
        String path = (String) request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
        String bestMatch = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String relative = new AntPathMatcher().extractPathWithinPattern(bestMatch, path);
        if (relative == null || relative.isBlank()) {
            return ResponseEntity.notFound().build();
        }

        Path potreeRoot = storageService.getPotreeDir(datasetId).toAbsolutePath().normalize();
        Path file = potreeRoot.resolve(relative).normalize();
        if (!file.startsWith(potreeRoot) || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }

        Resource resource = new FileSystemResource(file);
        MediaType contentType = MediaTypeFactory.getMediaType(file.getFileName().toString())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);

        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate, max-age=0")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .body(resource);
    }
}

