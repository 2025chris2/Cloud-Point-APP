package com.example.pointcloud.model;

public record TaskEvent(String type, Long taskId, int progress, String status, String message) {
}
