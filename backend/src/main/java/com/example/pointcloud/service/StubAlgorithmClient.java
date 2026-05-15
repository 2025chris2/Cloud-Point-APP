package com.example.pointcloud.service;

import org.springframework.stereotype.Service;

@Service
public class StubAlgorithmClient implements AlgorithmClient {
    @Override
    public void preprocess(long datasetId) {
        // stub: no-op
    }
}
