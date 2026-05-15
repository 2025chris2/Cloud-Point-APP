package com.example.pointcloud.service;

import com.example.pointcloud.config.PoissonProperties;
import com.example.pointcloud.model.Dataset;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class PoissonReconService {
    private final PoissonProperties properties;
    private final StorageService storageService;
    private final ObjectStorageService objectStorageService;

    public PoissonReconService(PoissonProperties properties,
                               StorageService storageService,
                               ObjectStorageService objectStorageService) {
        this.properties = properties;
        this.storageService = storageService;
        this.objectStorageService = objectStorageService;
    }

    public Path reconstruct(Dataset dataset, long taskId, String meshFormat, String extraArgs) {
        if (dataset == null) {
            throw new IllegalArgumentException("Dataset is required");
        }
        String bin = properties.getBin();
        if (bin == null || bin.isBlank()) {
            throw new IllegalStateException("PoissonRecon binary path is not configured");
        }
        Path binPath = Path.of(bin);
        if (!Files.exists(binPath)) {
            throw new IllegalStateException("PoissonRecon not found at " + bin);
        }

        Path workDir = storageService.getPoissonDir(taskId);
        storageService.ensureDir(workDir);

        Path input = resolveInputFile(dataset, workDir);
        String ext = resolveMeshExtension(meshFormat);
        String outputFile = "poisson_" + dataset.getId() + "_" + Instant.now().toEpochMilli() + "." + ext;
        Path output = workDir.resolve(outputFile);

        List<String> args = new ArrayList<>();
        args.add(binPath.toString());
        args.add("--in");
        args.add(input.toString());
        args.add("--out");
        args.add(output.toString());

        addArgs(args, properties.getExtraArgs());
        addArgs(args, extraArgs);

        ProcessBuilder builder = new ProcessBuilder(args);
        builder.directory(workDir.toFile());
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            process.getInputStream().transferTo(System.out);
            int code = process.waitFor();
            if (code != 0) {
                throw new IllegalStateException("PoissonRecon exited with code " + code);
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("PoissonRecon interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("PoissonRecon failed", e);
        }

        if (!Files.exists(output)) {
            throw new IllegalStateException("PoissonRecon finished but output is missing");
        }
        return output;
    }

    private Path resolveInputFile(Dataset dataset, Path workDir) {
        String storageKey = dataset.getStorageKey();
        if (storageKey != null) {
            try {
                Path path = Path.of(storageKey);
                if (Files.exists(path)) {
                    return path;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Resource resource = objectStorageService.load(storageKey);
            Path temp = workDir.resolve("poisson_input_" + Instant.now().toEpochMilli());
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return temp;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to resolve input file", e);
        }
    }

    private String resolveMeshExtension(String meshFormat) {
        if (meshFormat == null || meshFormat.isBlank()) {
            return "ply";
        }
        String clean = meshFormat.trim().toLowerCase();
        if (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        return clean.isBlank() ? "ply" : clean;
    }

    private void addArgs(List<String> args, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String token : raw.trim().split("\\s+")) {
            if (!token.isBlank()) {
                args.add(token);
            }
        }
    }
}
