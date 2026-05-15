package com.example.pointcloud.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.poisson")
public class PoissonProperties {
    private String bin;
    private String extraArgs;

    public String getBin() { return bin; }
    public void setBin(String bin) { this.bin = bin; }

    public String getExtraArgs() { return extraArgs; }
    public void setExtraArgs(String extraArgs) { this.extraArgs = extraArgs; }
}
