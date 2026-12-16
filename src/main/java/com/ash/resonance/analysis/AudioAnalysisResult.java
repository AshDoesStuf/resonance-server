package com.ash.resonance.analysis;

import java.util.List;
import java.util.Map;

public record AudioAnalysisResult(
        int sampleRate,
        int sourceSampleRate,
        int channels,
        long durationMs,
        long sampleCount,
        double rms,
        double peak,
        Waveform waveform,
        SpectralFeatures spectralFeatures,
        Map<String, Double> frequencyBands) {

    public record Waveform(List<Float> peak, List<Float> rms) { }

    public record SpectralFeatures(
            double dominantFrequencyHz,
            double centroidHz,
            double bandwidthHz,
            double rolloffHz,
            double flux) { }
}