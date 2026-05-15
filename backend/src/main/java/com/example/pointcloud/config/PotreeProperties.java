package com.example.pointcloud.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.potree")
public class PotreeProperties {
    private String mode = "disabled";
    private String converterBin;
    private String extraArgs;
    private boolean generatePage = false;

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }

    public String getConverterBin() { return converterBin; }
    public void setConverterBin(String converterBin) { this.converterBin = converterBin; }

    public String getExtraArgs() { return extraArgs; }
    public void setExtraArgs(String extraArgs) { this.extraArgs = extraArgs; }

    public boolean isGeneratePage() { return generatePage; }
    public void setGeneratePage(boolean generatePage) { this.generatePage = generatePage; }
}
