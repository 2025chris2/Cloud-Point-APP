package com.example.pointcloud.controller;

import com.example.pointcloud.model.Task;
import com.example.pointcloud.service.TaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class TaskController {
    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping("/api/v1/tasks")
    public List<Task> list() {
        return taskService.list();
    }

    @GetMapping("/api/v1/tasks/{id}")
    public ResponseEntity<Task> get(@PathVariable("id") long id) {
        Task task = taskService.get(id);
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(task);
    }

    @PostMapping("/api/v1/tasks/{id}/cancel")
    public ResponseEntity<Task> cancel(@PathVariable("id") long id) {
        Task task = taskService.cancel(id);
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(task);
    }
}

