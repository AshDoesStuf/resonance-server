package com.ash.resonance.analysis;

import com.ash.resonance.analysis.AudioAnalysisJobService.ClaimedJob;
import com.ash.resonance.library.MediaFile;
import com.ash.resonance.library.MediaFileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

@Component
public class AudioAnalysisWorker {
    private static final Logger log = LoggerFactory.getLogger(AudioAnalysisWorker.class);

    private final UUID workerId = UUID.randomUUID();
    private final AudioAnalysisProperties properties;
    private final AudioAnalysisJobService jobs;
    private final MediaFileRepository mediaFiles;
    private final FfmpegAudioDecoder decoder;
    private final StreamingStftAnalyzer analyzer;
    private final TaskScheduler leaseScheduler;

    public AudioAnalysisWorker(AudioAnalysisProperties properties, AudioAnalysisJobService jobs,
            MediaFileRepository mediaFiles, FfmpegAudioDecoder decoder,
            StreamingStftAnalyzer analyzer, TaskScheduler leaseScheduler) {
        this.properties = properties;
        this.jobs = jobs;
        this.mediaFiles = mediaFiles;
        this.decoder = decoder;
        this.analyzer = analyzer;
        this.leaseScheduler = leaseScheduler;
    }

    public void processAvailable() {
        while (properties.isEnabled()) {
            Optional<ClaimedJob> next = jobs.claimNext(workerId);
            if (next.isEmpty()) return;
            process(next.get());
        }
    }

    private void process(ClaimedJob job) {
        Instant started = Instant.now();
        log.info("Starting audio analysis: mediaFile={}, version={}, attempt={}",
                job.mediaFileId(), job.analysisVersion(), job.retryCount());
        ScheduledFuture<?> heartbeat = leaseScheduler.scheduleAtFixedRate(
                () -> jobs.renewLease(job.id(), workerId),
                Duration.ofSeconds(Math.max(10, properties.getLeaseSeconds() / 3)));
        try {
            MediaFile file = mediaFiles.findById(job.mediaFileId())
                    .orElseThrow(() -> new IllegalStateException("Media file no longer exists"));
            if (!file.getContentHash().equals(job.contentHash())) {
                throw new IllegalStateException("Media file content hash changed after queueing");
            }
            FfmpegAudioDecoder.SourceInfo sourceInfo = decoder.probe(file);
            StreamingStftAnalyzer.Accumulator accumulator = analyzer.newAccumulator(sourceInfo);
            decoder.decodeMono(file, sourceInfo, accumulator::accept);
            AudioAnalysisResult result = accumulator.finish();
            jobs.complete(job, result, workerId);
            log.info("Completed audio analysis: mediaFile={}, seconds={}, samples={}",
                    job.mediaFileId(), Duration.between(started, Instant.now()).toSeconds(), result.sampleCount());
        } catch (Exception failure) {
            try {
                jobs.fail(job, workerId, failure);
            } catch (Exception persistenceFailure) {
                failure.addSuppressed(persistenceFailure);
            }
            log.warn("Audio analysis failed: mediaFile={}, attempt={}, reason={}",
                    job.mediaFileId(), job.retryCount(), failure.getMessage());
        } finally {
            heartbeat.cancel(false);
        }
    }
}