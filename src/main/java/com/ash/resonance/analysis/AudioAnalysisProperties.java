package com.ash.resonance.analysis;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "resonance.audio-analysis")
public class AudioAnalysisProperties {
    private boolean enabled = true;
    @Min(1) @Max(32) private int workerCount = 1;
    @Min(1) private int batchSize = 10;
    @Min(8000) @Max(192000) private int sampleRate = 22050;
    @Min(256) @Max(32768) private int fftSize = 2048;
    @Positive private int hopSize = 512;
    @Min(16) @Max(65536) private int waveformBuckets = 4096;
    @Min(1) private int analysisVersion = 1;
    @Min(1) private int maxAttempts = 3;
    @Min(30) private int leaseSeconds = 180;
    @Min(500) private long pollIntervalMs = 5000;
    @NotBlank private String ffmpegPath = "ffmpeg";
    @NotBlank private String ffprobePath = "ffprobe";
    @NotEmpty @Valid private List<FrequencyBand> bands = new ArrayList<>(List.of(
            new FrequencyBand("subBass", 20, 60),
            new FrequencyBand("bass", 60, 250),
            new FrequencyBand("lowMid", 250, 500),
            new FrequencyBand("mid", 500, 2000),
            new FrequencyBand("upperMid", 2000, 4000),
            new FrequencyBand("presence", 4000, 8000),
            new FrequencyBand("brilliance", 8000, 11025)));

    @AssertTrue(message = "fft-size must be a power of two and hop-size must not exceed it")
    public boolean isFftConfigurationValid() {
        return Integer.bitCount(fftSize) == 1 && hopSize <= fftSize;
    }

    @AssertTrue(message = "frequency bands must have unique names and a positive, increasing range")
    public boolean areBandsValid() {
        return bands != null && !bands.isEmpty() && bands.stream().allMatch(band ->
                band != null && band.getName() != null && !band.getName().isBlank()
                        && band.getMinHz() >= 0 && band.getMaxHz() > band.getMinHz())
                && bands.stream().map(FrequencyBand::getName).distinct().count() == bands.size();
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getWorkerCount() { return workerCount; }
    public void setWorkerCount(int workerCount) { this.workerCount = workerCount; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    public int getSampleRate() { return sampleRate; }
    public void setSampleRate(int sampleRate) { this.sampleRate = sampleRate; }
    public int getFftSize() { return fftSize; }
    public void setFftSize(int fftSize) { this.fftSize = fftSize; }
    public int getHopSize() { return hopSize; }
    public void setHopSize(int hopSize) { this.hopSize = hopSize; }
    public int getWaveformBuckets() { return waveformBuckets; }
    public void setWaveformBuckets(int waveformBuckets) { this.waveformBuckets = waveformBuckets; }
    public int getAnalysisVersion() { return analysisVersion; }
    public void setAnalysisVersion(int analysisVersion) { this.analysisVersion = analysisVersion; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public int getLeaseSeconds() { return leaseSeconds; }
    public void setLeaseSeconds(int leaseSeconds) { this.leaseSeconds = leaseSeconds; }
    public long getPollIntervalMs() { return pollIntervalMs; }
    public void setPollIntervalMs(long pollIntervalMs) { this.pollIntervalMs = pollIntervalMs; }
    public String getFfmpegPath() { return ffmpegPath; }
    public void setFfmpegPath(String ffmpegPath) { this.ffmpegPath = ffmpegPath; }
    public String getFfprobePath() { return ffprobePath; }
    public void setFfprobePath(String ffprobePath) { this.ffprobePath = ffprobePath; }
    public List<FrequencyBand> getBands() { return bands; }
    public void setBands(List<FrequencyBand> bands) { this.bands = bands; }

    public static class FrequencyBand {
        @NotBlank private String name;
        @Min(0) private double minHz;
        @Positive private double maxHz;

        public FrequencyBand() { }
        public FrequencyBand(String name, double minHz, double maxHz) {
            this.name = name;
            this.minHz = minHz;
            this.maxHz = maxHz;
        }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public double getMinHz() { return minHz; }
        public void setMinHz(double minHz) { this.minHz = minHz; }
        public double getMaxHz() { return maxHz; }
        public void setMaxHz(double maxHz) { this.maxHz = maxHz; }
    }
}