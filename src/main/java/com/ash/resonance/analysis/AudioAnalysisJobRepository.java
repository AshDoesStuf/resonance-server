package com.ash.resonance.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AudioAnalysisJobRepository extends JpaRepository<AudioAnalysisJob, UUID> {
    Optional<AudioAnalysisJob> findFirstByMediaFileIdAndContentHashAndAnalysisVersionOrderByCreatedAtDesc(
            UUID mediaFileId, String contentHash, int analysisVersion);
}