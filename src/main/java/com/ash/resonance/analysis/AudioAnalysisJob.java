package com.ash.resonance.analysis;

import com.ash.resonance.common.UuidV7;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audio_analysis_jobs")
public class AudioAnalysisJob {
    @Id
    private UUID id = UuidV7.generate();

    @Column(name = "media_file_id", nullable = false)
    private UUID mediaFileId;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "analysis_version", nullable = false)
    private int analysisVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.PENDING;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt = Instant.now();

    @Column(name = "lease_owner")
    private UUID leaseOwner;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "failure_message", columnDefinition = "text")
    private String failureMessage;

    @Column(name = "result_json", columnDefinition = "text")
    private String resultJson;

    protected AudioAnalysisJob() { }

    public AudioAnalysisJob(UUID mediaFileId, String contentHash, int analysisVersion) {
        this.mediaFileId = mediaFileId;
        this.contentHash = contentHash;
        this.analysisVersion = analysisVersion;
    }

    public void claim(UUID owner, Instant now, Instant leaseEnd) {
        status = Status.PROCESSING;
        retryCount++;
        startedAt = now;
        leaseOwner = owner;
        leaseUntil = leaseEnd;
        failureMessage = null;
    }

    public void complete(String json, Instant now) {
        status = Status.COMPLETED;
        resultJson = json;
        completedAt = now;
        leaseOwner = null;
        leaseUntil = null;
        failureMessage = null;
    }

    public void fail(String message, Instant now, int maxAttempts) {
        failureMessage = message;
        leaseOwner = null;
        leaseUntil = null;
        if (retryCount < maxAttempts) {
            status = Status.PENDING;
            long delaySeconds = Math.min(3600, 30L << Math.min(retryCount - 1, 7));
            nextAttemptAt = now.plusSeconds(delaySeconds);
        } else {
            status = Status.FAILED;
            completedAt = now;
        }
    }

    public enum Status { PENDING, PROCESSING, COMPLETED, FAILED }

    public UUID getId() { return id; }
    public UUID getMediaFileId() { return mediaFileId; }
    public String getContentHash() { return contentHash; }
    public int getAnalysisVersion() { return analysisVersion; }
    public Status getStatus() { return status; }
    public int getRetryCount() { return retryCount; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public UUID getLeaseOwner() { return leaseOwner; }
    public Instant getLeaseUntil() { return leaseUntil; }
    public String getFailureMessage() { return failureMessage; }
    public String getResultJson() { return resultJson; }
}