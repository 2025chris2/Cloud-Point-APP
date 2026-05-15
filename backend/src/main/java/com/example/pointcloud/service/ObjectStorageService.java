package com.example.pointcloud.service;

import org.springframework.core.io.Resource;

public interface ObjectStorageService {
    String store(java.nio.file.Path source, String fileName);
    Resource load(String storageKey);
    void delete(String storageKey);
}
