package com.ash.resonance.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class AudioAnalysisScheduler {
    private static final Logger log = LoggerFactory.getLogger(AudioAnalysisScheduler.class);

    private final AudioAnalysisProperties properties;
    private final AudioAnalysisJobService jobs;
    private final AudioAnalysisWorker worker;
    private final Executor executor;
    private final AtomicInteger activeWorkers = new AtomicInteger();
    private final AtomicBoolean applicationReady = new AtomicBoolean();

    public AudioAnalysisScheduler(AudioAnalysisProperties properties, AudioAnalysisJobService jobs,
            AudioAnalysisWorker worker, @Qualifier("audioAnalysisExecutor") Executor executor) {
        this.properties = properties;
        this.jobs = jobs;
        this.worker = worker;
        this.executor = executor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        applicationReady.set(true);
        log.info("Audio analysis subsystem ready: enabled={}, workers={}, batchSize={}",
                properties.isEnabled(), properties.getWorkerCount(), properties.getBatchSize());
    }

    @Scheduled(fixedDelayString = "${resonance.audio-analysis.poll-interval-ms:5000}")
    public void poll() {
        if (!applicationReady.get() || !properties.isEnabled()) return;
        try {
            int discovered = jobs.discoverBatch();
            if (discovered > 0) {
                log.info("Audio analysis queue discovered {} new file(s)", discovered);
            }
            dispatchWorkers();
        } catch (Exception e) {
            log.error("Audio analysis scheduler poll failed", e);
        }
    }

    private void dispatchWorkers() {
        while (activeWorkers.get() < properties.getWorkerCount()) {
            activeWorkers.incrementAndGet();
            try {
                executor.execute(() -> {
                    try {
                        worker.processAvailable();
                    } catch (Exception e) {
                        log.error("Audio analysis worker stopped unexpectedly", e);
                    } finally {
                        activeWorkers.decrementAndGet();
                    }
                });
            } catch (RejectedExecutionException e) {
                activeWorkers.decrementAndGet();
                return;
            }
        }
    }
}