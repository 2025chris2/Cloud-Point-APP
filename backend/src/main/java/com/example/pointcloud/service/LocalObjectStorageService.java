package com.example.pointcloud.service;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class LocalObjectStorageService implements ObjectStorageService {
    private final StorageService storageService;

    public LocalObjectStorageService(StorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public String store(Path source, String fileName) {
        if (source == null) {
            throw new IllegalArgumentException("Source path is required");
        }
        Path target = storageService.getFilePath(fileName);
        storageService.ensureDir(target.getParent());
        try {
            if (!source.toAbsolutePath().equals(target.toAbsolutePath())) {
                Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to store file", e);
        }
        return target.toString();
    }

    @Override
    public Resource load(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("storageKey is required");
        }
        return new FileSystemResource(storageKey);
    }

    @Override
    public void delete(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Path.of(storageKey));
        } catch (Exception ignored) {
        }
    }
}
