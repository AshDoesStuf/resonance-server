package com.ash.resonance.analysis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AudioAnalysisJobService {
    @PersistenceContext
    private EntityManager entityManager;

    private final AudioAnalysisJobRepository repository;
    private final AudioAnalysisProperties properties;
    private final ObjectMapper objectMapper;

    public AudioAnalysisJobService(AudioAnalysisJobRepository repository,
            AudioAnalysisProperties properties, ObjectMapper objectMapper) {
        this.repository = repository;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public int discoverBatch() {
        @SuppressWarnings("unchecked")
        List<Object[]> candidates = entityManager.createNativeQuery("""
                SELECT f.id, f.content_hash
                FROM files f
                WHERE EXISTS (
                  SELECT 1 FROM tracks t
                  WHERE t.file_id = f.id AND t.source = 'LOCAL_UPLOAD' AND t.deleted_at IS NULL
                )
                AND NOT EXISTS (
                  SELECT 1 FROM audio_analysis_jobs j
                  WHERE j.media_file_id = f.id
                    AND j.content_hash = f.content_hash
                    AND j.analysis_version = :version
                )
                ORDER BY f.created_at, f.id
                LIMIT :batchSize
                """)
                .setParameter("version", properties.getAnalysisVersion())
                .setParameter("batchSize", properties.getBatchSize())
                .getResultList();

        int inserted = 0;
        for (Object[] candidate : candidates) {
            int changed = entityManager.createNativeQuery("""
                    INSERT INTO audio_analysis_jobs
                      (media_file_id, content_hash, analysis_version, status)
                    VALUES (:mediaFileId, :contentHash, :version, 'PENDING')
                    ON CONFLICT (media_file_id, content_hash, analysis_version) DO NOTHING
                    """)
                    .setParameter("mediaFileId", candidate[0])
                    .setParameter("contentHash", candidate[1])
                    .setParameter("version", properties.getAnalysisVersion())
                    .executeUpdate();
            inserted += changed;
        }
        return inserted;
    }

    @Transactional
    public Optional<ClaimedJob> claimNext(UUID owner) {
        Instant now = Instant.now();
        entityManager.createNativeQuery("""
                UPDATE audio_analysis_jobs
                SET status = 'PENDING', lease_owner = NULL, lease_until = NULL
                WHERE status = 'PROCESSING' AND lease_until < :now
                """).setParameter("now", now).executeUpdate();

        @SuppressWarnings("unchecked")
        List<UUID> ids = entityManager.createNativeQuery("""
                SELECT id FROM audio_analysis_jobs
                WHERE status = 'PENDING' AND next_attempt_at <= :now
                ORDER BY created_at, id
                LIMIT 1
                FOR UPDATE SKIP LOCKED
                """).setParameter("now", now).getResultList();
        if (ids.isEmpty()) {
            return Optional.empty();
        }

        AudioAnalysisJob job = entityManager.find(AudioAnalysisJob.class, ids.getFirst(), LockModeType.PESSIMISTIC_WRITE);
        job.claim(owner, now, now.plusSeconds(properties.getLeaseSeconds()));
        return Optional.of(new ClaimedJob(job.getId(), job.getMediaFileId(), job.getContentHash(),
                job.getAnalysisVersion(), job.getRetryCount()));
    }

    @Transactional
    public void renewLease(UUID jobId, UUID owner) {
        entityManager.createNativeQuery("""
                UPDATE audio_analysis_jobs SET lease_until = :leaseUntil
                WHERE id = :id AND status = 'PROCESSING' AND lease_owner = :owner
                """)
                .setParameter("leaseUntil", Instant.now().plusSeconds(properties.getLeaseSeconds()))
                .setParameter("id", jobId)
                .setParameter("owner", owner)
                .executeUpdate();
    }

    @Transactional
    public void complete(ClaimedJob claimed, AudioAnalysisResult result, UUID owner) {
        AudioAnalysisJob job = requireOwnedProcessingJob(claimed, owner);
        try {
            job.complete(objectMapper.writeValueAsString(result), Instant.now());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize audio analysis result", e);
        }
    }

    @Transactional
    public void fail(ClaimedJob claimed, UUID owner, Throwable failure) {
        AudioAnalysisJob job = requireOwnedProcessingJob(claimed, owner);
        String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        if (message.length() > 4000) {
            message = message.substring(0, 4000);
        }
        job.fail(message, Instant.now(), properties.getMaxAttempts());
    }

    @Transactional
    public Optional<AudioAnalysisJob> current(UUID mediaFileId, String contentHash) {
        return repository.findFirstByMediaFileIdAndContentHashAndAnalysisVersionOrderByCreatedAtDesc(
                mediaFileId, contentHash, properties.getAnalysisVersion());
    }

    @Transactional
    public AudioAnalysisController.AnalysisQueueStatus statusForOwner(UUID ownerId) {
        Object[] counts = (Object[]) entityManager.createNativeQuery("""
                SELECT COUNT(DISTINCT f.id),
                       COUNT(DISTINCT f.id) FILTER (WHERE j.status = 'PROCESSING'),
                       COUNT(DISTINCT f.id) FILTER (WHERE j.status = 'COMPLETED'),
                       COUNT(DISTINCT f.id) FILTER (WHERE j.status = 'FAILED')
                FROM files f
                JOIN tracks t ON t.file_id = f.id
                LEFT JOIN audio_analysis_jobs j
                  ON j.media_file_id = f.id
                 AND j.content_hash = f.content_hash
                 AND j.analysis_version = :version
                WHERE t.owner_id = :ownerId AND t.deleted_at IS NULL AND t.source = 'LOCAL_UPLOAD'
                """)
                .setParameter("version", properties.getAnalysisVersion())
                .setParameter("ownerId", ownerId)
                .getSingleResult();
        long total = ((Number) counts[0]).longValue();
        long processing = ((Number) counts[1]).longValue();
        long completed = ((Number) counts[2]).longValue();
        long failed = ((Number) counts[3]).longValue();
        long pending = Math.max(0, total - processing - completed - failed);
        return new AudioAnalysisController.AnalysisQueueStatus(total, pending, processing, completed, failed);
    }

    private AudioAnalysisJob requireOwnedProcessingJob(ClaimedJob claimed, UUID owner) {
        AudioAnalysisJob job = entityManager.find(AudioAnalysisJob.class, claimed.id(), LockModeType.PESSIMISTIC_WRITE);
        if (job == null || job.getStatus() != AudioAnalysisJob.Status.PROCESSING
                || !owner.equals(job.getLeaseOwner())) {
            throw new IllegalStateException("Analysis job lease was lost: " + claimed.id());
        }
        return job;
    }

    public record ClaimedJob(UUID id, UUID mediaFileId, String contentHash, int analysisVersion, int retryCount) { }
}