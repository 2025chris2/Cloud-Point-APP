package com.example.pointcloud.controller;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.model.Task;
import com.example.pointcloud.model.enums.TaskStatus;
import com.example.pointcloud.repository.DatasetRepository;
import com.example.pointcloud.service.TaskService;
import com.example.pointcloud.service.UploadCompatService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
public class LegacyFrontendCompatController {
    private final UploadCompatService uploadCompatService;
    private final TaskService taskService;
    private final DatasetRepository datasetRepository;

    public LegacyFrontendCompatController(UploadCompatService uploadCompatService,
                                          TaskService taskService,
                                          DatasetRepository datasetRepository) {
        this.uploadCompatService = uploadCompatService;
        this.taskService = taskService;
        this.datasetRepository = datasetRepository;
    }

    @PostMapping("/api/pointclouds/init")
    public UploadCompatService.InitResponse initUpload(@RequestBody(required = false) UploadInitRequest request) {
        UploadInitRequest payload = request == null ? new UploadInitRequest(null, null, null, null, null) : request;
        return uploadCompatService.init(payload.fileName(), payload.fileSize(), payload.chunkSize(), payload.projectId());
    }

    @PutMapping("/api/pointclouds/{id}/chunks")
    public ResponseEntity<Void> uploadChunk(@PathVariable("id") String id,
                                            @RequestHeader(name = "X-Chunk-Index", defaultValue = "0") int index,
                                            @RequestHeader(name = "X-Chunk-Count", defaultValue = "0") int count,
                                            @RequestBody byte[] body) {
        uploadCompatService.saveChunk(id, index, count, body);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/api/pointclouds/{id}/complete")
    public UploadCompatService.ProgressResponse completeUpload(@PathVariable("id") String id) {
        return uploadCompatService.complete(id);
    }

    @GetMapping("/api/pointclouds/{id}/status")
    public UploadCompatService.ProgressResponse uploadStatus(@PathVariable("id") String id) {
        return uploadCompatService.status(id);
    }

    @GetMapping(value = "/api/pointclouds/{id}/status/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter uploadStatusStream(@PathVariable("id") String id) {
        return uploadCompatService.stream(id);
    }

    @GetMapping("/api/algorithms")
    public List<AlgorithmMetadata> listAlgorithms() {
        Map<String, Object> emptySchema = Map.of("fields", List.of());
        return List.of(
                new AlgorithmMetadata("statistical_filter", "Statistical Filter", "Statistical outlier removal", emptySchema),
                new AlgorithmMetadata("voxel_downsample", "Voxel Downsample", "Voxel grid downsampling", emptySchema),
                new AlgorithmMetadata("radius_filter", "Radius Filter", "Radius based filtering", emptySchema),
                new AlgorithmMetadata("region_growing", "Region Growing", "Region growing segmentation", emptySchema),
                new AlgorithmMetadata("euclidean_cluster", "Euclidean Cluster", "Euclidean cluster extraction", emptySchema),
                new AlgorithmMetadata("plane_detect", "Plane Detect", "Plane detection", emptySchema),
                new AlgorithmMetadata("icp_registration", "ICP Registration", "Iterative closest point", emptySchema),
                new AlgorithmMetadata("feature_registration", "Feature Registration", "Feature based coarse registration", emptySchema),
                new AlgorithmMetadata("global_registration", "Global Registration", "Global registration", emptySchema)
        );
    }

    @PostMapping("/api/algorithms/{type}/execute")
    public ResponseEntity<ExecuteAlgorithmResponse> executeAlgorithm(@PathVariable("type") String type,
                                                                     @Valid @RequestBody ExecuteAlgorithmRequest request) {
        Long datasetId = resolveDatasetId(request);
        if (datasetId == null) {
            return ResponseEntity.badRequest().build();
        }
        Task task = taskService.createTask(datasetId, type);
        return ResponseEntity.ok(new ExecuteAlgorithmResponse(String.valueOf(task.getId()), "/api/tasks/" + task.getId() + "/status"));
    }

    @GetMapping("/api/tasks/{id}/status")
    public ResponseEntity<CompatTaskEvent> taskStatus(@PathVariable("id") long id) {
        Task task = taskService.get(id);
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(mapTask(task));
    }

    private Long resolveDatasetId(ExecuteAlgorithmRequest request) {
        if (request != null && request.objectId() != null) {
            try {
                long parsed = Long.parseLong(request.objectId());
                if (datasetRepository.existsById(parsed)) {
                    return parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        List<Dataset> latest = datasetRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
        if (!latest.isEmpty()) {
            return latest.get(0).getId();
        }
        return null;
    }

    private CompatTaskEvent mapTask(Task task) {
        String type = mapTaskType(task.getStatus());
        int progress = task.getProgress() == null ? 0 : task.getProgress();
        return new CompatTaskEvent(
                String.valueOf(task.getId()),
                type,
                progress,
                task.getMessage(),
                task.getResultDatasetId() == null ? null : String.valueOf(task.getResultDatasetId()),
                null,
                null
        );
    }

    private String mapTaskType(TaskStatus status) {
        if (status == null) {
            return "TASK_PROGRESS";
        }
        if (status == TaskStatus.COMPLETED) {
            return "TASK_COMPLETED";
        }
        if (status == TaskStatus.FAILED || status == TaskStatus.CANCELLED) {
            return "TASK_FAILED";
        }
        return "TASK_PROGRESS";
    }

    public record UploadInitRequest(
            String fileName,
            Long fileSize,
            String fileHash,
            Integer chunkSize,
            Long projectId
    ) {}

    public record AlgorithmMetadata(
            String type,
            String title,
            String description,
            Map<String, Object> schema
    ) {}

    public record ExecuteAlgorithmRequest(
            String objectId,
            Map<String, Object> params
    ) {}

    public record ExecuteAlgorithmResponse(
            String taskId,
            String statusUrl
    ) {}

    public record CompatTaskEvent(
            String taskId,
            String type,
            int progress,
            String message,
            String resultPointCloudId,
            double[] transformMatrix,
            String reportUrl
    ) {}
}
