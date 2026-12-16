package com.ash.resonance.analysis;

import com.ash.resonance.library.MediaFile;
import com.ash.resonance.storage.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.DoubleConsumer;

@Component
public class FfmpegAudioDecoder {
    private static final int STDERR_CAPTURE_LIMIT = 8192;

    private final AudioAnalysisProperties properties;
    private final FileStorageService storage;
    private final ObjectMapper objectMapper;

    public FfmpegAudioDecoder(AudioAnalysisProperties properties, FileStorageService storage, ObjectMapper objectMapper) {
        this.properties = properties;
        this.storage = storage;
        this.objectMapper = objectMapper;
    }

    public SourceInfo probe(MediaFile file) throws IOException, InterruptedException {
        Path path = storage.resolve(file.getStoragePath());
        Process process = new ProcessBuilder(properties.getFfprobePath(), "-v", "error", "-select_streams", "a:0",
                "-show_entries", "stream=sample_rate,channels,duration:format=duration", "-of", "json", path.toString())
                .start();
        AtomicReference<String> error = new AtomicReference<>("");
        Thread errorReader = drainError(process, error);
        byte[] output;
        try (InputStream stdout = process.getInputStream()) {
            output = stdout.readAllBytes();
        }
        int exitCode = process.waitFor();
        errorReader.join();
        if (exitCode != 0) {
            throw new IOException("ffprobe exited " + exitCode + ": " + error.get());
        }

        JsonNode root = objectMapper.readTree(output);
        JsonNode streams = root.path("streams");
        if (!streams.isArray() || streams.isEmpty()) {
            throw new IOException("No audio stream found");
        }
        JsonNode stream = streams.get(0);
        int sourceRate = parseInt(stream.path("sample_rate").asText(), 0);
        int channels = stream.path("channels").asInt(0);
        double duration = parseDouble(stream.path("duration").asText(),
                parseDouble(root.path("format").path("duration").asText(), 0));
        if (sourceRate <= 0 || channels <= 0 || !Double.isFinite(duration) || duration <= 0) {
            throw new IOException("ffprobe returned invalid audio stream metadata");
        }
        return new SourceInfo(sourceRate, channels, Math.round(duration * 1000));
    }

    public void decodeMono(MediaFile file, SourceInfo info, DoubleConsumer sampleConsumer)
            throws IOException, InterruptedException {
        Path path = storage.resolve(file.getStoragePath());
        Process process = new ProcessBuilder(properties.getFfmpegPath(), "-v", "error", "-nostdin", "-i",
                path.toString(), "-map", "0:a:0", "-ar", Integer.toString(properties.getSampleRate()),
                "-c:a", "pcm_f32le", "-f", "f32le", "pipe:1").start();
        AtomicReference<String> error = new AtomicReference<>("");
        Thread errorReader = drainError(process, error);
        IOException readFailure = null;
        try (InputStream stdout = process.getInputStream()) {
            readInterleavedPcm(stdout, info.channels(), sampleConsumer);
        } catch (IOException e) {
            readFailure = e;
            process.destroyForcibly();
        } catch (RuntimeException e) {
            process.destroyForcibly();
            throw e;
        }
        int exitCode = process.waitFor();
        errorReader.join();
        if (readFailure != null) {
            throw readFailure;
        }
        if (exitCode != 0) {
            throw new IOException("ffmpeg exited " + exitCode + ": " + error.get());
        }
    }

    private static void readInterleavedPcm(InputStream input, int channels, DoubleConsumer consumer) throws IOException {
        int frameBytes = channels * Float.BYTES;
        byte[] buffer = new byte[64 * 1024 + frameBytes];
        int carried = 0;
        int read;
        while ((read = input.read(buffer, carried, buffer.length - carried)) != -1) {
            int available = carried + read;
            int completeBytes = available - available % frameBytes;
            ByteBuffer samples = ByteBuffer.wrap(buffer, 0, completeBytes).order(ByteOrder.LITTLE_ENDIAN);
            while (samples.remaining() >= frameBytes) {
                double sum = 0;
                for (int channel = 0; channel < channels; channel++) {
                    sum += samples.getFloat();
                }
                consumer.accept(sum / channels);
            }
            carried = available - completeBytes;
            System.arraycopy(buffer, completeBytes, buffer, 0, carried);
        }
        if (carried != 0) {
            throw new IOException("Decoder returned incomplete PCM sample frame");
        }
    }

    private static Thread drainError(Process process, AtomicReference<String> captured) {
        Thread thread = Thread.ofVirtual().start(() -> {
            try (InputStream stream = process.getErrorStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[1024];
                int read;
                while ((read = stream.read(buffer)) != -1) {
                    int remaining = STDERR_CAPTURE_LIMIT - bytes.size();
                    if (remaining > 0) {
                        bytes.write(buffer, 0, Math.min(read, remaining));
                    }
                }
                captured.set(bytes.toString(java.nio.charset.StandardCharsets.UTF_8).trim());
            } catch (IOException e) {
                captured.set("Could not read decoder diagnostics: " + e.getMessage());
            }
        });
        return thread;
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (NumberFormatException e) { return fallback; }
    }

    private static double parseDouble(String value, double fallback) {
        try { return Double.parseDouble(value); } catch (NumberFormatException e) { return fallback; }
    }

    public record SourceInfo(int sampleRate, int channels, long durationMs) { }
}