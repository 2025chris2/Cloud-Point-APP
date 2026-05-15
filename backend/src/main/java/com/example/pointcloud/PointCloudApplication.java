package com.example.pointcloud;

import com.example.pointcloud.config.CloudCompareProperties;
import com.example.pointcloud.config.DeepSeekProperties;
import com.example.pointcloud.config.PotreeProperties;
import com.example.pointcloud.config.PoissonProperties;
import com.example.pointcloud.config.StorageProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
@EnableConfigurationProperties({StorageProperties.class, CloudCompareProperties.class, PotreeProperties.class, PoissonProperties.class, DeepSeekProperties.class})
public class PointCloudApplication {
    public static void main(String[] args) {
        SpringApplication.run(PointCloudApplication.class, args);
    }
}
