package com.example.pointcloud.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.storage")
public class StorageProperties {
    private String basePath;
    private String potreePath;
    private String cloudcomparePath;
    private String poissonPath;

    public String getBasePath() { return basePath; }
    public void setBasePath(String basePath) { this.basePath = basePath; }

    public String getPotreePath() { return potreePath; }
    public void setPotreePath(String potreePath) { this.potreePath = potreePath; }

    public String getCloudcomparePath() { return cloudcomparePath; }
    public void setCloudcomparePath(String cloudcomparePath) { this.cloudcomparePath = cloudcomparePath; }

    public String getPoissonPath() { return poissonPath; }
    public void setPoissonPath(String poissonPath) { this.poissonPath = poissonPath; }
}
