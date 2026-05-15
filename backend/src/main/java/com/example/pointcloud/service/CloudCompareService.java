package com.example.pointcloud.service;

import com.example.pointcloud.config.CloudCompareProperties;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class CloudCompareService {
    private final CloudCompareProperties properties;

    public CloudCompareService(CloudCompareProperties properties) {
        this.properties = properties;
    }

    public CloudCompareRunResult run(Path workDir,
                                     List<String> inputPaths,
                                     List<String> commands,
                                     String cloudFormat,
                                     String meshFormat,
                                     boolean saveClouds,
                                     boolean saveMeshes) {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("CloudCompare is disabled");
        }
        if (properties.getBin() == null || properties.getBin().isBlank()) {
            throw new IllegalStateException("CloudCompare binary path is not configured");
        }
        List<String> args = new ArrayList<>();
        args.add(properties.getBin());
        args.add("-SILENT");
        args.add("-AUTO_SAVE");
        args.add("OFF");
        if (inputPaths != null) {
            for (String path : inputPaths) {
                args.add("-O");
                args.add(path);
            }
        }
        if (commands != null) {
            args.addAll(commands);
        }
        if (cloudFormat != null && !cloudFormat.isBlank()) {
            args.add("-C_EXPORT_FMT");
            args.add(cloudFormat);
        }
        if (meshFormat != null && !meshFormat.isBlank()) {
            args.add("-M_EXPORT_FMT");
            args.add(meshFormat);
        }
        if (saveClouds) {
            args.add("-SAVE_CLOUDS");
        }
        if (saveMeshes) {
            args.add("-SAVE_MESHES");
        }

        try {
            Files.createDirectories(workDir);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create CloudCompare work directory", e);
        }

        ProcessBuilder builder = new ProcessBuilder(args);
        builder.directory(workDir.toFile());
        builder.redirectErrorStream(true);
        int code;
        try {
            Process process = builder.start();
            process.getInputStream().transferTo(System.out);
            code = process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("CloudCompare interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("CloudCompare failed", e);
        }
        if (code != 0) {
            throw new IllegalStateException("CloudCompare exited with code " + code);
        }

        Set<String> inputNames = new HashSet<>();
        if (inputPaths != null) {
            for (String path : inputPaths) {
                inputNames.add(Path.of(path).getFileName().toString());
            }
        }

        List<Path> outputs = new ArrayList<>();
        try {
            Files.list(workDir)
                    .filter(Files::isRegularFile)
                    .filter(p -> !inputNames.contains(p.getFileName().toString()))
                    .filter(p -> !p.getFileName().toString().equalsIgnoreCase("cc_log.txt"))
                    .forEach(outputs::add);
        } catch (Exception ignored) {
        }

        return new CloudCompareRunResult(Instant.now(), outputs);
    }

    public record CloudCompareRunResult(Instant finishedAt, List<Path> outputFiles) {}
}
