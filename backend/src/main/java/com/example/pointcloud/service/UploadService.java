package com.example.pointcloud.service;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.model.enums.DatasetStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class UploadService {
    private final StorageService storageService;
    private final DatasetService datasetService;
    private final ObjectStorageService objectStorageService;

    public UploadService(StorageService storageService, DatasetService datasetService, ObjectStorageService objectStorageService) {
        this.storageService = storageService;
        this.datasetService = datasetService;
        this.objectStorageService = objectStorageService;
    }

    public String initUpload() {
        String uploadId = UUID.randomUUID().toString();
        storageService.ensureDir(storageService.getChunksDir(uploadId));
        return uploadId;
    }

    public void saveChunk(String uploadId, int index, MultipartFile file) {
        if (uploadId == null || uploadId.isBlank()) {
            throw new IllegalArgumentException("uploadId is required");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("chunk file is required");
        }
        try (InputStream in = file.getInputStream()) {
            saveChunk(uploadId, index, in);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to store chunk: " + e.getMessage(), e);
        }
    }

    public void saveChunk(String uploadId, int index, byte[] content) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("chunk file is required");
        }
        try (InputStream in = new ByteArrayInputStream(content)) {
            saveChunk(uploadId, index, in);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to store chunk: " + e.getMessage(), e);
        }
    }

    private void saveChunk(String uploadId, int index, InputStream in) {
        if (uploadId == null || uploadId.isBlank()) {
            throw new IllegalArgumentException("uploadId is required");
        }
        Path dir = storageService.getChunksDir(uploadId);
        storageService.ensureDir(dir);
        Path target = dir.resolve(index + ".part");
        try {
            Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to store chunk to " + target + ": " + e.getMessage(), e);
        }
    }

    public Dataset completeUpload(String uploadId, long projectId, String fileName) {
        if (uploadId == null || uploadId.isBlank()) {
            throw new IllegalArgumentException("uploadId is required");
        }
        Path chunkDir = storageService.getChunksDir(uploadId);
        if (!Files.exists(chunkDir)) {
            throw new IllegalArgumentException("uploadId not found");
        }
        String safeName = fileName == null || fileName.isBlank()
                ? ("upload_" + Instant.now().toEpochMilli())
                : fileName;
        String finalName = Instant.now().toEpochMilli() + "_" + safeName;
        Path target = storageService.getFilePath(finalName);
        storageService.ensureDir(target.getParent());
        List<Path> chunkFiles;
        try (var stream = Files.list(chunkDir)) {
            chunkFiles = stream
                    .filter(p -> p.getFileName().toString().endsWith(".part"))
                    .sorted(Comparator.comparingInt(this::chunkIndex))
                    .toList();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read chunks", e);
        }
        if (chunkFiles.isEmpty()) {
            throw new IllegalArgumentException("No chunks uploaded");
        }
        validateChunkOrder(chunkFiles);

        try (var out = Files.newOutputStream(target)) {
            for (Path chunk : chunkFiles) {
                try (InputStream in = Files.newInputStream(chunk)) {
                    in.transferTo(out);
                } catch (Exception e) {
                    throw new IllegalStateException("Failed to merge chunk " + chunk.getFileName(), e);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to merge chunks", e);
        }

        String format = null;
        int dot = safeName.lastIndexOf('.');
        if (dot > 0 && dot < safeName.length() - 1) {
            format = safeName.substring(dot + 1).toUpperCase();
        }
        long size = 0L;
        try {
            size = Files.size(target);
        } catch (Exception ignored) {
        }
        String storageKey = objectStorageService.store(target, finalName);
        Dataset dataset = datasetService.create(projectId, stripExtension(safeName), storageKey, size, format);
        dataset.setStatus(DatasetStatus.READY);
        deleteDirectory(chunkDir);
        return dataset;
    }

    private int chunkIndex(Path chunkFile) {
        String name = chunkFile.getFileName().toString();
        String value = name.replace(".part", "");
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid chunk file name: " + name, e);
        }
    }

    private void validateChunkOrder(List<Path> chunkFiles) {
        for (int i = 0; i < chunkFiles.size(); i++) {
            int actual = chunkIndex(chunkFiles.get(i));
            if (actual != i) {
                throw new IllegalArgumentException("Missing chunk index: expected " + i + " but got " + actual);
            }
        }
    }

    private String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private void deleteDirectory(Path dir) {
        try {
            Files.walk(dir)
                    .sorted((a, b) -> Integer.compare(b.getNameCount(), a.getNameCount()))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (Exception ignored) {
                        }
                    });
        } catch (Exception ignored) {
        }
    }
}
