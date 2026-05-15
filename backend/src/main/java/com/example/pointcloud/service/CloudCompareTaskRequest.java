package com.example.pointcloud.service;

import java.util.List;

public record CloudCompareTaskRequest(
        List<String> commands,
        String outputName,
        String cloudFormat,
        String meshFormat,
        boolean saveClouds,
        boolean saveMeshes,
        Long extraDatasetId
) {
}
