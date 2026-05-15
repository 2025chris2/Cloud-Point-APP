package com.example.pointcloud.service;

import com.example.pointcloud.model.Dataset;
import com.example.pointcloud.model.Task;
import com.example.pointcloud.model.TaskEvent;
import com.example.pointcloud.model.enums.DatasetStatus;
import com.example.pointcloud.model.enums.TaskStatus;
import com.example.pointcloud.repository.TaskRepository;
import com.example.pointcloud.ws.TaskCompatWebSocketHandler;
import com.example.pointcloud.ws.TaskProgressWebSocketHandler;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TaskService {
    private final TaskRepository taskRepository;
    private final TaskProgressWebSocketHandler wsHandler;
    private final TaskCompatWebSocketHandler compatWsHandler;
    private final DatasetService datasetService;
    private final AlgorithmClient algorithmClient;
    private final CloudCompareService cloudCompareService;
    private final PotreeConversionService potreeConversionService;
    private final PoissonReconService poissonReconService;
    private final ObjectStorageService objectStorageService;
    private final StorageService storageService;
    private final Set<Long> cancelledTasks = ConcurrentHashMap.newKeySet();
    private final Set<Long> runningPotreeDatasets = ConcurrentHashMap.newKeySet();

    public TaskService(TaskRepository taskRepository,
                       TaskProgressWebSocketHandler wsHandler,
                       TaskCompatWebSocketHandler compatWsHandler,
                       DatasetService datasetService,
                       AlgorithmClient algorithmClient,
                       CloudCompareService cloudCompareService,
                       PotreeConversionService potreeConversionService,
                       PoissonReconService poissonReconService,
                       ObjectStorageService objectStorageService,
                       StorageService storageService) {
        this.taskRepository = taskRepository;
        this.wsHandler = wsHandler;
        this.compatWsHandler = compatWsHandler;
        this.datasetService = datasetService;
        this.algorithmClient = algorithmClient;
        this.cloudCompareService = cloudCompareService;
        this.potreeConversionService = potreeConversionService;
        this.poissonReconService = poissonReconService;
        this.objectStorageService = objectStorageService;
        this.storageService = storageService;
    }

    public List<Task> list() {
        return taskRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    public Task get(long id) {
        return taskRepository.findById(id).orElse(null);
    }

    public Task createTask(long datasetId, String type) {
        Task task = new Task();
        task.setDatasetId(datasetId);
        task.setType(type);
        task.setStatus(TaskStatus.QUEUED);
        task.setProgress(0);
        task.setMessage("Queued");
        task.setCreatedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        task = taskRepository.save(task);
        datasetService.updateStatus(datasetId, DatasetStatus.PROCESSING);
        runTaskAsync(task.getId());
        return task;
    }

    public Task createPotreeTask(long datasetId) {
        Dataset dataset = datasetService.get(datasetId);
        if (dataset == null) {
            return null;
        }
        Task active = findActivePotreeTask(datasetId);
        if (active != null) {
            return active;
        }
        Task task = new Task();
        task.setDatasetId(datasetId);
        task.setType("POTREE_CONVERT");
        task.setStatus(TaskStatus.QUEUED);
        task.setProgress(0);
        task.setMessage("Queued");
        task.setCreatedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        task = taskRepository.save(task);
        datasetService.updateStatus(datasetId, DatasetStatus.PROCESSING);
        runPotreeAsync(task.getId());
        return task;
    }

    public Task createCloudCompareTask(long datasetId, CloudCompareTaskRequest request) {
        Dataset dataset = datasetService.get(datasetId);
        if (dataset == null) {
            return null;
        }
        List<String> commands = request.commands() == null ? List.of() : request.commands();
        String type = commands.isEmpty() ? "CLOUDCOMPARE" : "CC:" + commands.get(0);
        Task task = new Task();
        task.setDatasetId(datasetId);
        task.setType(type);
        task.setStatus(TaskStatus.QUEUED);
        task.setProgress(0);
        task.setMessage("Queued");
        task.setCreatedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        task = taskRepository.save(task);
        datasetService.updateStatus(datasetId, DatasetStatus.PROCESSING);
        runCloudCompareAsync(task.getId(), request);
        return task;
    }

    public Task createPoissonTask(long datasetId, PoissonTaskRequest request) {
        Dataset dataset = datasetService.get(datasetId);
        if (dataset == null) {
            return null;
        }
        Task task = new Task();
        task.setDatasetId(datasetId);
        task.setType("POISSON");
        task.setStatus(TaskStatus.QUEUED);
        task.setProgress(0);
        task.setMessage("Queued");
        task.setCreatedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        task = taskRepository.save(task);
        datasetService.updateStatus(datasetId, DatasetStatus.PROCESSING);
        runPoissonAsync(task.getId(), request);
        return task;
    }

    public Task cancel(long taskId) {
        Task task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return null;
        }
        if (task.getStatus() == TaskStatus.COMPLETED ||
                task.getStatus() == TaskStatus.FAILED ||
                task.getStatus() == TaskStatus.CANCELLED) {
            return task;
        }
        cancelledTasks.add(taskId);
        updateTask(task, TaskStatus.CANCELLED, task.getProgress(), "Cancelled");
        datasetService.updateStatus(task.getDatasetId(), DatasetStatus.READY);
        return task;
    }

    @Async("taskExecutor")
    public void runTaskAsync(Long taskId) {
        Task task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        if (task.getStatus() == TaskStatus.CANCELLED) {
            return;
        }
        try {
            updateTask(task, TaskStatus.RUNNING, 0, "Started");
            algorithmClient.preprocess(task.getDatasetId());

            for (int i = 1; i <= 10; i++) {
                if (cancelledTasks.contains(taskId)) {
                    return;
                }
                Thread.sleep(350);
                updateTask(task, TaskStatus.RUNNING, i * 10, "Processing " + (i * 10) + "%");
            }

            updateTask(task, TaskStatus.COMPLETED, 100, "Completed");
            datasetService.updateStatus(task.getDatasetId(), DatasetStatus.READY);
        } catch (Exception e) {
            updateTask(task, TaskStatus.FAILED, task.getProgress(), "Failed: " + e.getMessage());
            datasetService.updateStatus(task.getDatasetId(), DatasetStatus.ERROR);
        } finally {
            cancelledTasks.remove(taskId);
        }
    }

    @Async("taskExecutor")
    public void runPotreeAsync(Long taskId) {
        Task task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        if (task.getStatus() == TaskStatus.CANCELLED) {
            return;
        }
        long datasetId = task.getDatasetId();
        if (!runningPotreeDatasets.add(datasetId)) {
            updateTask(task, TaskStatus.FAILED, 0, "Skipped: another POTREE_CONVERT task is running");
            datasetService.updateStatus(datasetId, DatasetStatus.READY);
            cancelledTasks.remove(taskId);
            return;
        }
        try {
            runPotreeInternal(task);
        } finally {
            runningPotreeDatasets.remove(datasetId);
            cancelledTasks.remove(taskId);
        }
    }

    private Task findActivePotreeTask(long datasetId) {
        Instant cutoff = Instant.now().minusSeconds(10 * 60);
        List<Task> tasks = taskRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
        for (Task task : tasks) {
            if (task == null) {
                continue;
            }
            if (task.getDatasetId() != datasetId) {
                continue;
            }
            if (!"POTREE_CONVERT".equals(task.getType())) {
                continue;
            }
            if (task.getStatus() != TaskStatus.QUEUED && task.getStatus() != TaskStatus.RUNNING) {
                continue;
            }
            Instant heartbeat = task.getUpdatedAt() != null ? task.getUpdatedAt() : task.getCreatedAt();
            if (heartbeat != null && heartbeat.isAfter(cutoff)) {
                return task;
            }
        }
        return null;
    }

    private void runPotreeInternal(Task task) {
        updateTask(task, TaskStatus.RUNNING, 5, "Preparing");
        Dataset dataset = datasetService.get(task.getDatasetId());
        if (dataset == null) {
            updateTask(task, TaskStatus.FAILED, 0, "Dataset not found");
            return;
        }
        try {
            updateTask(task, TaskStatus.RUNNING, 35, "Converting");
            potreeConversionService.convert(dataset);
            updateTask(task, TaskStatus.RUNNING, 90, "Finalizing");
            datasetService.updateStatus(task.getDatasetId(), DatasetStatus.READY);
            updateTask(task, TaskStatus.COMPLETED, 100, "Completed");
        } catch (Exception e) {
            datasetService.updateStatus(task.getDatasetId(), DatasetStatus.READY);
            updateTask(task, TaskStatus.FAILED, task.getProgress(), "Failed: " + e.getMessage());
        }
    }

    @Async("taskExecutor")
    public void runCloudCompareAsync(Long taskId, CloudCompareTaskRequest request) {
        Task task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        if (task.getStatus() == TaskStatus.CANCELLED) {
            return;
        }
        Dataset base = datasetService.get(task.getDatasetId());
        if (base == null) {
            updateTask(task, TaskStatus.FAILED, 0, "Dataset not found");
            return;
        }
        try {
            updateTask(task, TaskStatus.RUNNING, 5, "Preparing");
            List<String> inputPaths = new ArrayList<>();
            inputPaths.add(copyToWorkDir(base, taskId, "input0"));
            if (request.extraDatasetId() != null) {
                Dataset extra = datasetService.get(request.extraDatasetId());
                if (extra != null) {
                    inputPaths.add(copyToWorkDir(extra, taskId, "input1"));
                }
            }
            updateTask(task, TaskStatus.RUNNING, 25, "Running CloudCompare");
            String cloudFormat = normalizeCloudFormat(request.cloudFormat(), request.saveClouds());

            CloudCompareService.CloudCompareRunResult result = cloudCompareService.run(
                    storageService.getCloudCompareDir(taskId),
                    inputPaths,
                    request.commands() == null ? List.of() : request.commands(),
                    cloudFormat,
                    request.meshFormat(),
                    request.saveClouds(),
                    request.saveMeshes()
            );

            updateTask(task, TaskStatus.RUNNING, 85, "Storing outputs");
            List<Long> createdIds = storeOutputs(base.getProjectId(), base.getName(), result.outputFiles(), request.outputName());
            if (!createdIds.isEmpty()) {
                task.setResultDatasetId(createdIds.get(0));
            }
            datasetService.updateStatus(base.getId(), DatasetStatus.READY);
            updateTask(task, TaskStatus.COMPLETED, 100, createdIds.isEmpty() ? "Completed (no outputs)" : "Completed");
        } catch (Exception e) {
            datasetService.updateStatus(base.getId(), DatasetStatus.READY);
            updateTask(task, TaskStatus.FAILED, task.getProgress(), "Failed: " + e.getMessage());
        }
    }

    @Async("taskExecutor")
    public void runPoissonAsync(Long taskId, PoissonTaskRequest request) {
        Task task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        if (task.getStatus() == TaskStatus.CANCELLED) {
            return;
        }
        Dataset base = datasetService.get(task.getDatasetId());
        if (base == null) {
            updateTask(task, TaskStatus.FAILED, 0, "Dataset not found");
            return;
        }
        try {
            updateTask(task, TaskStatus.RUNNING, 5, "Preparing");
            updateTask(task, TaskStatus.RUNNING, 25, "Running PoissonRecon");

            Path output = poissonReconService.reconstruct(base, taskId, request.meshFormat(), request.extraArgs());

            updateTask(task, TaskStatus.RUNNING, 85, "Storing output");
            Long createdId = storeSingleOutput(base.getProjectId(), base.getName(), output, request.outputName());
            if (createdId != null) {
                task.setResultDatasetId(createdId);
            }
            datasetService.updateStatus(base.getId(), DatasetStatus.READY);
            updateTask(task, TaskStatus.COMPLETED, 100, createdId == null ? "Completed (no output)" : "Completed");
        } catch (Exception e) {
            datasetService.updateStatus(base.getId(), DatasetStatus.READY);
            updateTask(task, TaskStatus.FAILED, task.getProgress(), "Failed: " + e.getMessage());
        }
    }

    private String copyToWorkDir(Dataset dataset, long taskId, String alias) {
        Path workDir = storageService.getCloudCompareDir(taskId);
        storageService.ensureDir(workDir);
        String ext = dataset.getFormat() != null ? dataset.getFormat().toLowerCase() : "bin";
        Path target = workDir.resolve(alias + "_" + dataset.getId() + "." + ext);
        try {
            if (dataset.getStorageKey() != null) {
                Path path = Path.of(dataset.getStorageKey());
                if (Files.exists(path)) {
                    Files.copy(path, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    return target.toString();
                }
            }
            try (var in = objectStorageService.load(dataset.getStorageKey()).getInputStream()) {
                Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return target.toString();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to copy dataset to work dir", e);
        }
    }

    private List<Long> storeOutputs(long projectId, String baseName, List<Path> outputs, String outputName) {
        List<Long> ids = new ArrayList<>();
        int total = outputs.size();
        for (int i = 0; i < total; i++) {
            Path output = outputs.get(i);
            try {
                String fileName = output.getFileName().toString();
                String format = null;
                int dot = fileName.lastIndexOf('.');
                if (dot > 0 && dot < fileName.length() - 1) {
                    format = fileName.substring(dot + 1).toUpperCase();
                }
                String nameStem = dot > 0 ? fileName.substring(0, dot) : fileName;
                long size = Files.size(output);
                String finalName = System.currentTimeMillis() + "_" + fileName;
                Path target = storageService.getFilePath(finalName);
                Files.copy(output, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                String storageKey = objectStorageService.store(target, finalName);
                try {
                    Files.deleteIfExists(output);
                } catch (Exception ignored) {
                }
                String baseOutputName = outputName != null && !outputName.isBlank()
                        ? outputName
                        : baseName + "_cc_" + nameStem;
                String datasetName = total > 1 ? baseOutputName + "_" + (i + 1) : baseOutputName;
                Dataset created = datasetService.create(projectId, datasetName, storageKey, size, format);
                ids.add(created.getId());
            } catch (Exception ignored) {
            }
        }
        return ids;
    }

    private Long storeSingleOutput(long projectId, String baseName, Path output, String outputName) {
        if (output == null) {
            return null;
        }
        try {
            String fileName = output.getFileName().toString();
            String format = null;
            int dot = fileName.lastIndexOf('.');
            if (dot > 0 && dot < fileName.length() - 1) {
                format = fileName.substring(dot + 1).toUpperCase();
            }
            long size = Files.size(output);
            String finalName = System.currentTimeMillis() + "_" + fileName;
            String storageKey = objectStorageService.store(output, finalName);
            String baseOutputName = outputName != null && !outputName.isBlank()
                    ? outputName
                    : baseName + "_poisson";
            Dataset created = datasetService.create(projectId, baseOutputName, storageKey, size, format);
            return created.getId();
        } catch (Exception ignored) {
            return null;
        }
    }

    private void updateTask(Task task, TaskStatus status, int progress, String message) {
        task.setStatus(status);
        task.setProgress(progress);
        task.setMessage(message);
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);
        TaskEvent event = new TaskEvent("taskProgress", task.getId(), task.getProgress(), task.getStatus().name(), task.getMessage());
        wsHandler.broadcast(event);
        compatWsHandler.publish(task);
    }

    private String normalizeCloudFormat(String cloudFormat, boolean saveClouds) {
        if (cloudFormat != null && !cloudFormat.isBlank()) {
            return cloudFormat.trim().toUpperCase();
        }
        if (saveClouds) {
            return "LAS";
        }
        return null;
    }

    public record PoissonTaskRequest(
            String outputName,
            String cloudFormat,
            String meshFormat,
            boolean saveClouds,
            boolean saveMeshes,
            String extraArgs
    ) {}
}
