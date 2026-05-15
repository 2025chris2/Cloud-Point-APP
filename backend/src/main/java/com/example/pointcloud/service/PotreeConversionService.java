package com.example.pointcloud.service;

import com.example.pointcloud.config.PotreeProperties;
import com.example.pointcloud.model.Dataset;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class PotreeConversionService {
    private final PotreeProperties properties;
    private final StorageService storageService;
    private final ObjectStorageService objectStorageService;
    private final DatasetService datasetService;

    public PotreeConversionService(PotreeProperties properties,
                                   StorageService storageService,
                                   ObjectStorageService objectStorageService,
                                   DatasetService datasetService) {
        this.properties = properties;
        this.storageService = storageService;
        this.objectStorageService = objectStorageService;
        this.datasetService = datasetService;
    }

    public boolean isEnabled() {
        return !"disabled".equalsIgnoreCase(properties.getMode());
    }

    public void convert(Dataset dataset) {
        if (dataset == null) {
            throw new IllegalArgumentException("Dataset is required");
        }
        String mode = properties.getMode() == null ? "disabled" : properties.getMode().toLowerCase();
        if ("disabled".equals(mode)) {
            throw new IllegalStateException("Potree conversion is disabled");
        }
        if ("stub".equals(mode)) {
            createStubOutput(dataset);
            datasetService.updatePreviewKey(dataset.getId(), "/api/v1/potree/" + dataset.getId() + "/cloud.js");
            return;
        }
        if (!"converter".equals(mode)) {
            throw new IllegalStateException("Unknown potree mode: " + mode);
        }
        String bin = properties.getConverterBin();
        if (bin == null || bin.isBlank()) {
            throw new IllegalStateException("PotreeConverter binary path is not configured");
        }
        Path binPath = Path.of(bin);
        if (!Files.exists(binPath)) {
            throw new IllegalStateException("PotreeConverter not found at " + bin);
        }

        Path input = resolveInputFile(dataset);
        Path outputDir = storageService.getPotreeDir(dataset.getId());
        Path parentDir = outputDir.getParent();
        if (parentDir == null) {
            throw new IllegalStateException("Invalid potree output path: " + outputDir);
        }
        Path stagingDir = parentDir.resolve(outputDir.getFileName() + "_staging_" + Instant.now().toEpochMilli());
        try {
            Files.createDirectories(parentDir);
            if (Files.exists(stagingDir)) {
                deleteDirectory(stagingDir);
            }
            Files.createDirectories(stagingDir);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to prepare potree staging directory", e);
        }

        List<String> args = new ArrayList<>();
        args.add(binPath.toString());
        args.add(input.toString());
        args.add("-o");
        args.add(stagingDir.toString());
        if (properties.isGeneratePage()) {
            args.add("-p");
            args.add("viewer");
        }
        String extraArgs = properties.getExtraArgs();
        if (extraArgs != null && !extraArgs.isBlank()) {
            for (String token : extraArgs.trim().split("\\s+")) {
                if (!token.isBlank()) {
                    args.add(token);
                }
            }
        }

        ProcessBuilder builder = new ProcessBuilder(args);
        builder.directory(stagingDir.toFile());
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            process.getInputStream().transferTo(System.out);
            int code = process.waitFor();
            if (code != 0) {
                throw new IllegalStateException("PotreeConverter exited with code " + code);
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Potree conversion interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Potree conversion failed", e);
        }

        Path cloudJs = stagingDir.resolve("cloud.js");
        if (!Files.exists(cloudJs)) {
            throw new IllegalStateException("Potree conversion completed but cloud.js is missing");
        }
        replaceOutputDirAtomically(stagingDir, outputDir);
        datasetService.updatePreviewKey(dataset.getId(), "/api/v1/potree/" + dataset.getId() + "/cloud.js");
    }

    private void replaceOutputDirAtomically(Path stagingDir, Path outputDir) {
        Path backupDir = outputDir.resolveSibling(outputDir.getFileName() + "_backup_" + Instant.now().toEpochMilli());
        try {
            if (Files.exists(outputDir)) {
                Files.move(outputDir, backupDir, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(stagingDir, outputDir, StandardCopyOption.REPLACE_EXISTING);
            if (Files.exists(backupDir)) {
                deleteDirectory(backupDir);
            }
        } catch (Exception e) {
            // Fallback for Windows file locks: copy staged files into output directory.
            try {
                copyDirectory(stagingDir, outputDir);
                if (Files.exists(backupDir)) {
                    deleteDirectory(backupDir);
                }
                return;
            } catch (Exception copyError) {
                // Best effort rollback so we do not leave output unavailable.
                try {
                    if (!Files.exists(outputDir) && Files.exists(backupDir)) {
                        Files.move(backupDir, outputDir, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (Exception ignored) {
                }
                throw new IllegalStateException("Failed to finalize potree output directory", copyError);
            }
        } finally {
            if (Files.exists(stagingDir)) {
                deleteDirectory(stagingDir);
            }
        }
    }

    private void copyDirectory(Path source, Path target) {
        try {
            Files.createDirectories(target);
            Files.walk(source).forEach(path -> {
                try {
                    Path relative = source.relativize(path);
                    Path destination = target.resolve(relative);
                    if (Files.isDirectory(path)) {
                        Files.createDirectories(destination);
                    } else {
                        Files.createDirectories(destination.getParent());
                        Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (Exception ex) {
                    throw new IllegalStateException("Failed to copy potree output: " + path, ex);
                }
            });
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to copy potree output directory", e);
        }
    }

    private Path resolveInputFile(Dataset dataset) {
        String storageKey = dataset.getStorageKey();
        if (storageKey != null) {
            try {
                Path path = Path.of(storageKey);
                if (Files.exists(path)) {
                    return path;
                }
                // Compatibility fallback for historical records when base storage path changed.
                if (path.getFileName() != null) {
                    Path byFileName = storageService.getFilePath(path.getFileName().toString());
                    if (Files.exists(byFileName)) {
                        return byFileName;
                    }
                }
                if (!path.isAbsolute()) {
                    Path byRelativeKey = storageService.getFilePath(storageKey);
                    if (Files.exists(byRelativeKey)) {
                        return byRelativeKey;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Resource resource = objectStorageService.load(storageKey);
            Path temp = storageService.getCloudCompareDir(dataset.getId()).resolve("potree_input_" + Instant.now().toEpochMilli());
            Files.createDirectories(temp.getParent());
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return temp;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to resolve input file", e);
        }
    }

    private void createStubOutput(Dataset dataset) {
        Path outputDir = storageService.getPotreeDir(dataset.getId());
        try {
            Files.createDirectories(outputDir);
            Files.createDirectories(outputDir.resolve("data"));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create stub potree output", e);
        }
        String json = "{\n" +
                "  \"version\": \"1.7\",\n" +
                "  \"octreeDir\": \"data\",\n" +
                "  \"points\": 0,\n" +
                "  \"spacing\": 1.0,\n" +
                "  \"scale\": 0.001,\n" +
                "  \"hierarchyStepSize\": 5,\n" +
                "  \"boundingBox\": {\"lx\": 0, \"ly\": 0, \"lz\": 0, \"ux\": 1, \"uy\": 1, \"uz\": 1},\n" +
                "  \"tightBoundingBox\": {\"lx\": 0, \"ly\": 0, \"lz\": 0, \"ux\": 1, \"uy\": 1, \"uz\": 1},\n" +
                "  \"pointAttributes\": [\"POSITION_CARTESIAN\"]\n" +
                "}\n";
        try {
            Files.writeString(outputDir.resolve("cloud.js"), json, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to write stub cloud.js", e);
        }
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
