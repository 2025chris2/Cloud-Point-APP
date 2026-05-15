package com.example.pointcloud.service;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.model.enums.DatasetStatus;
import com.example.pointcloud.repository.DatasetRepository;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Service
public class DatasetService {
    private final DatasetRepository datasetRepository;
    private final StorageService storageService;
    private final ObjectStorageService objectStorageService;

    public DatasetService(DatasetRepository datasetRepository,
                          StorageService storageService,
                          ObjectStorageService objectStorageService) {
        this.datasetRepository = datasetRepository;
        this.storageService = storageService;
        this.objectStorageService = objectStorageService;
    }

    public List<Dataset> listByProject(long projectId) {
        return datasetRepository.findByProjectId(projectId).stream()
                .map(this::normalizePreviewKey)
                .toList();
    }

    public Dataset get(long id) {
        return normalizePreviewKey(datasetRepository.findById(id).orElse(null));
    }

    public Dataset create(long projectId, String name, String storageKey, long fileSize, String format) {
        Dataset dataset = new Dataset();
        dataset.setProjectId(projectId);
        dataset.setName(name);
        dataset.setStatus(DatasetStatus.READY);
        dataset.setPointCount(0L);
        dataset.setFileSize(fileSize);
        dataset.setFormat(format);
        dataset.setStorageKey(storageKey);
        dataset = datasetRepository.save(dataset);
        String previewKey = resolvePreviewKey(dataset.getId());
        if (previewKey != null) {
            dataset.setPreviewKey(previewKey);
            dataset = datasetRepository.save(dataset);
        }
        return dataset;
    }

    public Dataset updatePreviewKey(long id, String previewKey) {
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return null;
        }
        dataset.setPreviewKey(previewKey);
        return datasetRepository.save(dataset);
    }

    public Dataset updateStatus(long id, DatasetStatus status) {
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return null;
        }
        dataset.setStatus(status);
        return datasetRepository.save(dataset);
    }

    public Dataset rename(long id, String name) {
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return null;
        }
        if (name == null || name.isBlank()) {
            return dataset;
        }
        dataset.setName(name.trim());
        return datasetRepository.save(dataset);
    }

    public boolean delete(long id) {
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return false;
        }
        datasetRepository.deleteById(id);
        cleanupDataset(dataset);
        return true;
    }

    private Dataset normalizePreviewKey(Dataset dataset) {
        if (dataset == null) {
            return null;
        }
        String current = dataset.getPreviewKey();
        String defaultKey = "/api/v1/potree/" + dataset.getId() + "/cloud.js";
        if (current == null || current.isBlank()) {
            String resolved = resolvePreviewKey(dataset.getId());
            if (resolved != null) {
                dataset.setPreviewKey(resolved);
                return datasetRepository.save(dataset);
            }
            return dataset;
        }
        if (defaultKey.equals(current)) {
            String resolved = resolvePreviewKey(dataset.getId());
            if (resolved == null) {
                dataset.setPreviewKey(null);
                return datasetRepository.save(dataset);
            }
        }
        return dataset;
    }

    private String resolvePreviewKey(long datasetId) {
        Path cloud = storageService.getPotreeDir(datasetId).resolve("cloud.js");
        try {
            if (Files.exists(cloud)) {
                return "/api/v1/potree/" + datasetId + "/cloud.js";
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void cleanupDataset(Dataset dataset) {
        try {
            objectStorageService.delete(dataset.getStorageKey());
        } catch (Exception ignored) {
        }
        deleteDirectory(storageService.getPotreeDir(dataset.getId()));
    }

    private void deleteDirectory(Path dir) {
        if (dir == null) {
            return;
        }
        try {
            if (!Files.exists(dir)) {
                return;
            }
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
