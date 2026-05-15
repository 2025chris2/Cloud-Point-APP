package com.example.pointcloud.service;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.model.Project;
import com.example.pointcloud.repository.ProjectRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class UploadCompatService {
    private final UploadService uploadService;
    private final ProjectRepository projectRepository;
    private final ConcurrentMap<String, UploadContext> contexts = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public UploadCompatService(UploadService uploadService, ProjectRepository projectRepository) {
        this.uploadService = uploadService;
        this.projectRepository = projectRepository;
    }

    public InitResponse init(String fileName, Long fileSize, Integer chunkSize, Long projectId) {
        String id = uploadService.initUpload();
        UploadContext context = new UploadContext();
        context.id = id;
        context.fileName = safeFileName(fileName);
        context.fileSize = fileSize == null ? 0L : Math.max(0L, fileSize);
        context.chunkSize = chunkSize == null ? 0 : Math.max(0, chunkSize);
        context.projectId = projectId != null && projectId > 0 ? projectId : null;
        context.status = "pending";
        context.progress = 0;
        context.message = "Pending";
        context.createdAt = Instant.now();
        if (context.fileSize > 0 && context.chunkSize > 0) {
            context.totalChunks = (int) Math.ceil((double) context.fileSize / context.chunkSize);
        }
        contexts.put(id, context);
        publish(id);

        return new InitResponse(
                id,
                context.status,
                "/api/pointclouds/" + id + "/status",
                estimateSeconds(context.fileSize),
                "/api/pointclouds/" + id + "/chunks"
        );
    }

    public void saveChunk(String id, int index, int chunkCount, byte[] content) {
        UploadContext context = requireContext(id);
        uploadService.saveChunk(id, index, content);
        context.uploadedChunks.add(index);
        if (chunkCount > 0) {
            context.totalChunks = chunkCount;
        }
        context.status = "processing";
        context.progress = estimateUploadProgress(context);
        context.message = "Uploading";
        publish(id);
    }

    public ProgressResponse complete(String id) {
        UploadContext context = requireContext(id);
        context.status = "processing";
        context.progress = Math.max(context.progress, 96);
        context.message = "Merging";
        publish(id);

        try {
            long targetProjectId = resolveProjectId(context.projectId);
            Dataset created = uploadService.completeUpload(id, targetProjectId, context.fileName);
            context.datasetId = created != null ? created.getId() : null;
            context.status = "completed";
            context.progress = 100;
            context.message = "Completed";
            publish(id);
            return snapshot(context);
        } catch (RuntimeException ex) {
            context.status = "failed";
            context.message = ex.getMessage() == null ? "Upload failed" : ex.getMessage();
            publish(id);
            throw ex;
        }
    }

    public ProgressResponse status(String id) {
        UploadContext context = requireContext(id);
        return snapshot(context);
    }

    public SseEmitter stream(String id) {
        UploadContext context = requireContext(id);
        SseEmitter emitter = new SseEmitter(0L);
        emitters.computeIfAbsent(id, key -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> removeEmitter(id, emitter));
        emitter.onTimeout(() -> removeEmitter(id, emitter));
        send(emitter, snapshot(context));
        return emitter;
    }

    private UploadContext requireContext(String id) {
        UploadContext context = contexts.get(id);
        if (context == null) {
            throw new IllegalArgumentException("upload id not found");
        }
        return context;
    }

    private String safeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "upload_" + Instant.now().toEpochMilli();
        }
        return fileName;
    }

    private int estimateUploadProgress(UploadContext context) {
        if (context.totalChunks != null && context.totalChunks > 0) {
            int ratio = (int) Math.round((context.uploadedChunks.size() * 100.0) / context.totalChunks);
            return Math.min(95, Math.max(1, ratio));
        }
        if (context.uploadedChunks.isEmpty()) {
            return 0;
        }
        return 50;
    }

    private long estimateSeconds(long fileSize) {
        if (fileSize <= 0) {
            return 5;
        }
        long seconds = Math.max(5L, Math.round(fileSize / (3.0 * 1024 * 1024)));
        return Math.min(seconds, 300L);
    }

    private long resolveProjectId(Long requestedProjectId) {
        if (requestedProjectId != null && requestedProjectId > 0 && projectRepository.existsById(requestedProjectId)) {
            return requestedProjectId;
        }
        Project project = projectRepository.findAll(Sort.by(Sort.Direction.ASC, "id")).stream().findFirst().orElse(null);
        if (project != null) {
            return project.getId();
        }
        Project created = new Project();
        created.setName("Demo Project");
        created.setDescription("Auto created for legacy upload compatibility");
        return projectRepository.save(created).getId();
    }

    private void publish(String id) {
        ProgressResponse payload = status(id);
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(id);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            send(emitter, payload);
            if (isDone(payload.status())) {
                emitter.complete();
            }
        }
        if (isDone(payload.status())) {
            emitters.remove(id);
        }
    }

    private void send(SseEmitter emitter, ProgressResponse payload) {
        try {
            emitter.send(SseEmitter.event().data(payload));
        } catch (Exception e) {
            emitter.completeWithError(e);
        }
    }

    private void removeEmitter(String id, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(id);
        if (list == null) {
            return;
        }
        list.remove(emitter);
        if (list.isEmpty()) {
            emitters.remove(id);
        }
    }

    private boolean isDone(String status) {
        return "completed".equals(status) || "failed".equals(status);
    }

    private ProgressResponse snapshot(UploadContext context) {
        return new ProgressResponse(
                context.id,
                context.status,
                context.progress,
                context.message,
                context.datasetId
        );
    }

    public record InitResponse(
            String id,
            String status,
            String progressUrl,
            long estimatedTime,
            String uploadUrl
    ) {}

    public record ProgressResponse(
            String id,
            String status,
            int progress,
            String message,
            Long datasetId
    ) {}

    private static class UploadContext {
        private String id;
        private String fileName;
        private long fileSize;
        private int chunkSize;
        private Long projectId;
        private Integer totalChunks;
        private String status;
        private int progress;
        private String message;
        private Instant createdAt;
        private Long datasetId;
        private final Set<Integer> uploadedChunks = ConcurrentHashMap.newKeySet();
    }
}
