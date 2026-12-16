package com.ash.resonance.analysis;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AudioAnalysisJobTest {
    @Test
    void transitionsFromPendingThroughProcessingToCompleted() {
        AudioAnalysisJob job = new AudioAnalysisJob(UUID.randomUUID(), "a".repeat(64), 1);
        Instant now = Instant.now();

        job.claim(UUID.randomUUID(), now, now.plusSeconds(180));
        assertEquals(AudioAnalysisJob.Status.PROCESSING, job.getStatus());
        assertEquals(1, job.getRetryCount());

        job.complete("{\"sampleCount\":1}", now.plusSeconds(1));
        assertEquals(AudioAnalysisJob.Status.COMPLETED, job.getStatus());
        assertEquals("{\"sampleCount\":1}", job.getResultJson());
        assertNull(job.getLeaseOwner());
    }

    @Test
    void retriesFailuresAndStopsAtConfiguredAttemptLimit() {
        AudioAnalysisJob job = new AudioAnalysisJob(UUID.randomUUID(), "b".repeat(64), 2);
        UUID worker = UUID.randomUUID();
        Instant now = Instant.now();

        job.claim(worker, now, now.plusSeconds(180));
        job.fail("temporary decoder error", now, 3);
        assertEquals(AudioAnalysisJob.Status.PENDING, job.getStatus());
        assertEquals("temporary decoder error", job.getFailureMessage());

        job.claim(worker, now.plusSeconds(30), now.plusSeconds(210));
        job.fail("corrupt input", now.plusSeconds(31), 2);
        assertEquals(AudioAnalysisJob.Status.FAILED, job.getStatus());
        assertEquals(2, job.getRetryCount());
    }

    @Test
    void contentHashAndVersionRemainPartOfJobIdentity() {
        UUID mediaFileId = UUID.randomUUID();
        AudioAnalysisJob oldContent = new AudioAnalysisJob(mediaFileId, "c".repeat(64), 1);
        AudioAnalysisJob replacedContent = new AudioAnalysisJob(mediaFileId, "d".repeat(64), 1);
        AudioAnalysisJob newAlgorithm = new AudioAnalysisJob(mediaFileId, "c".repeat(64), 2);

        assertEquals("c".repeat(64), oldContent.getContentHash());
        assertEquals("d".repeat(64), replacedContent.getContentHash());
        assertEquals(2, newAlgorithm.getAnalysisVersion());
    }
}