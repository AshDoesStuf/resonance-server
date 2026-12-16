package com.ash.resonance.analysis;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StreamingStftAnalyzerTest {
    @Test
    void identifiesSineAndComputesStreamingWaveformAndLevels() {
        AudioAnalysisProperties properties = new AudioAnalysisProperties();
        properties.setSampleRate(8192);
        properties.setFftSize(1024);
        properties.setHopSize(256);
        properties.setWaveformBuckets(8);
        properties.setBands(List.of(new AudioAnalysisProperties.FrequencyBand("tone", 400, 500)));
        StreamingStftAnalyzer analyzer = new StreamingStftAnalyzer(properties);
        StreamingStftAnalyzer.Accumulator accumulator = analyzer.newAccumulator(
                new FfmpegAudioDecoder.SourceInfo(8192, 2, 1000));

        for (int i = 0; i < 8192; i++) {
            accumulator.accept(0.5 * Math.sin(2 * Math.PI * 440 * i / 8192));
        }
        AudioAnalysisResult result = accumulator.finish();

        assertEquals(8192, result.sampleCount());
        assertEquals(0.5 / Math.sqrt(2), result.rms(), 0.002);
        assertEquals(0.5, result.peak(), 0.002);
        assertEquals(440, result.spectralFeatures().dominantFrequencyHz(), 8.0);
        assertEquals(440, result.spectralFeatures().centroidHz(), 2.0);
        assertTrue(result.spectralFeatures().rolloffHz() > 400);
        assertTrue(result.spectralFeatures().bandwidthHz() > 0);
        assertEquals(8, result.waveform().peak().size());
        assertTrue(result.frequencyBands().get("tone") > 0);
    }

    @Test
    void hannWindowHasZeroEndpointsAndUnitCenter() {
        double[] window = StreamingStftAnalyzer.Accumulator.hann(5);
        assertEquals(0, window[0], 1e-12);
        assertEquals(1, window[2], 1e-12);
        assertEquals(0, window[4], 1e-12);
    }

    @Test
    void preservesFloatPcmValuesAboveFullScale() {
        AudioAnalysisProperties properties = new AudioAnalysisProperties();
        properties.setSampleRate(8192);
        properties.setFftSize(1024);
        properties.setHopSize(256);
        properties.setWaveformBuckets(16);
        StreamingStftAnalyzer.Accumulator accumulator = new StreamingStftAnalyzer(properties)
                .newAccumulator(new FfmpegAudioDecoder.SourceInfo(8192, 1, 1));

        accumulator.accept(1.5);
        AudioAnalysisResult result = accumulator.finish();

        assertEquals(1.5, result.rms(), 1e-12);
        assertEquals(1.5, result.peak(), 1e-12);
    }
}