package com.example.pointcloud.service;

import com.example.pointcloud.config.StorageProperties;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class StorageService {
    private final StorageProperties properties;

    public StorageService(StorageProperties properties) {
        this.properties = properties;
    }

    public Path getBaseDir() {
        return Path.of(properties.getBasePath());
    }

    public Path getUploadsDir() {
        return getBaseDir().resolve("uploads");
    }

    public Path getChunksDir(String uploadId) {
        return getUploadsDir().resolve(uploadId);
    }

    public Path getFilesDir() {
        return getBaseDir().resolve("files");
    }

    public Path getFilePath(String fileName) {
        return getFilesDir().resolve(fileName);
    }

    public Path getPotreeDir(long datasetId) {
        if (properties.getPotreePath() != null && !properties.getPotreePath().isBlank()) {
            return Path.of(properties.getPotreePath()).resolve(String.valueOf(datasetId));
        }
        return getBaseDir().resolve("potree").resolve(String.valueOf(datasetId));
    }

    public Path getCloudCompareDir(long taskId) {
        if (properties.getCloudcomparePath() != null && !properties.getCloudcomparePath().isBlank()) {
            return Path.of(properties.getCloudcomparePath()).resolve(String.valueOf(taskId));
        }
        return getBaseDir().resolve("cc_tasks").resolve(String.valueOf(taskId));
    }

    public Path getPoissonDir(long taskId) {
        if (properties.getPoissonPath() != null && !properties.getPoissonPath().isBlank()) {
            return Path.of(properties.getPoissonPath()).resolve(String.valueOf(taskId));
        }
        return getBaseDir().resolve("poisson").resolve(String.valueOf(taskId));
    }

    public void ensureDir(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("Path is required");
        }
        try {
            Files.createDirectories(path);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create directory: " + path, e);
        }
    }
}
