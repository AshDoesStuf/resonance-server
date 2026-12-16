package com.ash.resonance.analysis;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class StreamingStftAnalyzer {
    private final AudioAnalysisProperties properties;

    public StreamingStftAnalyzer(AudioAnalysisProperties properties) {
        this.properties = properties;
    }

    public Accumulator newAccumulator(FfmpegAudioDecoder.SourceInfo sourceInfo) {
        return new Accumulator(properties, sourceInfo);
    }

    public static final class Accumulator {
        private final AudioAnalysisProperties properties;
        private final FfmpegAudioDecoder.SourceInfo sourceInfo;
        private final double[] frame;
        private final double[] window;
        private final double[] real;
        private final double[] imaginary;
        private final double[] magnitudes;
        private final double[] previousMagnitude;
        private final double[] waveformPeak;
        private final double[] waveformSumSquares;
        private final long[] waveformCounts;
        private final double windowSum;
        private final int[][] bandBinRanges;
        private final double[] bandPower;
        private long sampleCount;
        private double sumSquares;
        private double peak;
        private int filled;
        private double dominantFrequencySum;
        private double centroidSum;
        private double bandwidthSum;
        private double rolloffSum;
        private double fluxSum;
        private long frameCount;

        private Accumulator(AudioAnalysisProperties properties, FfmpegAudioDecoder.SourceInfo sourceInfo) {
            this.properties = properties;
            this.sourceInfo = sourceInfo;
            frame = new double[properties.getFftSize()];
            window = hann(frame.length);
            real = new double[frame.length];
            imaginary = new double[frame.length];
            magnitudes = new double[frame.length / 2 + 1];
            previousMagnitude = new double[frame.length / 2 + 1];
            windowSum = windowSum(window);
            waveformPeak = new double[properties.getWaveformBuckets()];
            waveformSumSquares = new double[properties.getWaveformBuckets()];
            waveformCounts = new long[properties.getWaveformBuckets()];
                bandBinRanges = new int[properties.getBands().size()][2];
                bandPower = new double[properties.getBands().size()];
                for (int i = 0; i < properties.getBands().size(); i++) {
                AudioAnalysisProperties.FrequencyBand band = properties.getBands().get(i);
                bandBinRanges[i][0] = Math.min(magnitudes.length,
                    (int) Math.ceil(band.getMinHz() * frame.length / properties.getSampleRate()));
                bandBinRanges[i][1] = Math.min(magnitudes.length,
                    (int) Math.ceil(band.getMaxHz() * frame.length / properties.getSampleRate()));
                }
        }

        public void accept(double sample) {
            sumSquares += sample * sample;
            peak = Math.max(peak, Math.abs(sample));
            int bucket = waveformBucket(sampleCount, sourceInfo.durationMs());
            waveformPeak[bucket] = Math.max(waveformPeak[bucket], Math.abs(sample));
            waveformSumSquares[bucket] += sample * sample;
            waveformCounts[bucket]++;
            sampleCount++;

            frame[filled++] = sample;
            if (filled == frame.length) {
                analyzeFrame();
                int remaining = frame.length - properties.getHopSize();
                System.arraycopy(frame, properties.getHopSize(), frame, 0, remaining);
                filled = remaining;
            }
        }

        public AudioAnalysisResult finish() {
            if (sampleCount == 0) {
                throw new IllegalStateException("Decoder produced no PCM samples");
            }
            List<Float> wavePeak = new ArrayList<>(waveformPeak.length);
            List<Float> waveRms = new ArrayList<>(waveformPeak.length);
            for (int i = 0; i < waveformPeak.length; i++) {
                wavePeak.add((float) waveformPeak[i]);
                waveRms.add(waveformCounts[i] == 0 ? 0f
                        : (float) Math.sqrt(waveformSumSquares[i] / waveformCounts[i]));
            }
            double frames = Math.max(1, frameCount);
            Map<String, Double> bands = new LinkedHashMap<>();
            for (int i = 0; i < bandPower.length; i++) {
                bands.put(properties.getBands().get(i).getName(), bandPower[i] / frames);
            }
            long durationMs = Math.round(sampleCount * 1000.0 / properties.getSampleRate());
            return new AudioAnalysisResult(properties.getSampleRate(), sourceInfo.sampleRate(), sourceInfo.channels(),
                    durationMs, sampleCount, Math.sqrt(sumSquares / sampleCount), peak,
                    new AudioAnalysisResult.Waveform(wavePeak, waveRms),
                        new AudioAnalysisResult.SpectralFeatures(dominantFrequencySum / frames, centroidSum / frames,
                            bandwidthSum / frames,
                            rolloffSum / frames, fluxSum / frames), bands);
        }

        private int waveformBucket(long index, long durationMs) {
            long expectedSamples = Math.max(1, Math.round(durationMs * properties.getSampleRate() / 1000.0));
            return (int) Math.min(waveformPeak.length - 1, index * waveformPeak.length / expectedSamples);
        }

        private void analyzeFrame() {
            for (int i = 0; i < frame.length; i++) {
                real[i] = frame[i] * window[i];
                imaginary[i] = 0;
            }
            fft(real, imaginary);

            int bins = real.length / 2 + 1;
            double magnitudeSum = 0;
            double weightedFrequency = 0;
            double scale = 2.0 / windowSum;
            int dominantBin = 0;
            for (int bin = 0; bin < bins; bin++) {
                double magnitude = Math.hypot(real[bin], imaginary[bin]) * scale;
                if (bin == 0 || bin == real.length / 2) {
                    magnitude *= 0.5;
                }
                magnitudes[bin] = magnitude;
                if (magnitude > magnitudes[dominantBin]) dominantBin = bin;
                double frequency = bin * properties.getSampleRate() / (double) real.length;
                magnitudeSum += magnitude;
                weightedFrequency += frequency * magnitude;
            }
            if (magnitudeSum > 0) {
                double centroid = weightedFrequency / magnitudeSum;
                double variance = 0;
                double cumulative = 0;
                double rolloff = 0;
                double flux = 0;
                for (int bin = 0; bin < bins; bin++) {
                    double frequency = bin * properties.getSampleRate() / (double) real.length;
                    double normalized = magnitudes[bin] / magnitudeSum;
                    double delta = normalized - previousMagnitude[bin];
                    if (delta > 0) flux += delta;
                    previousMagnitude[bin] = normalized;
                    variance += (frequency - centroid) * (frequency - centroid) * magnitudes[bin];
                    cumulative += magnitudes[bin];
                    if (rolloff == 0 && cumulative >= magnitudeSum * 0.85) rolloff = frequency;
                }
                for (int band = 0; band < bandPower.length; band++) {
                    for (int bin = bandBinRanges[band][0]; bin < bandBinRanges[band][1]; bin++) {
                        bandPower[band] += magnitudes[bin] * magnitudes[bin];
                    }
                }
                centroidSum += centroid;
                dominantFrequencySum += dominantBin * properties.getSampleRate() / (double) real.length;
                bandwidthSum += Math.sqrt(variance / magnitudeSum);
                rolloffSum += rolloff;
                fluxSum += flux;
            } else {
                for (int bin = 0; bin < bins; bin++) previousMagnitude[bin] = 0;
            }
            frameCount++;
        }

        private double windowSum(double[] values) {
            double sum = 0;
            for (double value : values) sum += value;
            return sum;
        }

        static double[] hann(int size) {
            double[] result = new double[size];
            for (int i = 0; i < size; i++) {
                result[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (size - 1));
            }
            return result;
        }

        private static void fft(double[] real, double[] imaginary) {
            int size = real.length;
            for (int i = 1, j = 0; i < size; i++) {
                int bit = size >> 1;
                while ((j & bit) != 0) {
                    j ^= bit;
                    bit >>= 1;
                }
                j ^= bit;
                if (i < j) {
                    double temp = real[i]; real[i] = real[j]; real[j] = temp;
                    temp = imaginary[i]; imaginary[i] = imaginary[j]; imaginary[j] = temp;
                }
            }
            for (int length = 2; length <= size; length <<= 1) {
                double angle = -2 * Math.PI / length;
                double stepReal = Math.cos(angle);
                double stepImaginary = Math.sin(angle);
                for (int start = 0; start < size; start += length) {
                    double twiddleReal = 1;
                    double twiddleImaginary = 0;
                    for (int offset = 0; offset < length / 2; offset++) {
                        int even = start + offset;
                        int odd = even + length / 2;
                        double oddReal = real[odd] * twiddleReal - imaginary[odd] * twiddleImaginary;
                        double oddImaginary = real[odd] * twiddleImaginary + imaginary[odd] * twiddleReal;
                        real[odd] = real[even] - oddReal;
                        imaginary[odd] = imaginary[even] - oddImaginary;
                        real[even] += oddReal;
                        imaginary[even] += oddImaginary;
                        double nextReal = twiddleReal * stepReal - twiddleImaginary * stepImaginary;
                        twiddleImaginary = twiddleReal * stepImaginary + twiddleImaginary * stepReal;
                        twiddleReal = nextReal;
                    }
                }
            }
        }
    }
}