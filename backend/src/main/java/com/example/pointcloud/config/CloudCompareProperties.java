package com.example.pointcloud.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.cloudcompare")
public class CloudCompareProperties {
    private boolean enabled = true;
    private String bin;
    private String workPath;
    private String helpCache;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getBin() { return bin; }
    public void setBin(String bin) { this.bin = bin; }

    public String getWorkPath() { return workPath; }
    public void setWorkPath(String workPath) { this.workPath = workPath; }

    public String getHelpCache() { return helpCache; }
    public void setHelpCache(String helpCache) { this.helpCache = helpCache; }
}
