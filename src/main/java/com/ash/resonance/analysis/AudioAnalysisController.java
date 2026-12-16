package com.ash.resonance.analysis;

import com.ash.resonance.auth.AuthenticatedPrincipal;
import com.ash.resonance.library.MediaFile;
import com.ash.resonance.library.MediaFileRepository;
import com.ash.resonance.library.Track;
import com.ash.resonance.library.TrackRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping("/api/v1/library")
public class AudioAnalysisController {
    private final TrackRepository tracks;
    private final MediaFileRepository mediaFiles;
    private final AudioAnalysisJobService jobService;
    private final AudioAnalysisProperties properties;
    private final ObjectMapper objectMapper;

    public AudioAnalysisController(TrackRepository tracks, MediaFileRepository mediaFiles,
            AudioAnalysisJobService jobService,
            AudioAnalysisProperties properties, ObjectMapper objectMapper) {
        this.tracks = tracks;
        this.mediaFiles = mediaFiles;
        this.jobService = jobService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/tracks/{trackId}/analysis")
    public ResponseEntity<AnalysisResponse> getAnalysis(
            @AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID trackId) {
        Track track = tracks.findById(trackId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Track not found"));
        if (!track.getOwnerId().equals(principal.userId())) {
            throw new ResponseStatusException(FORBIDDEN, "Not your track");
        }
        if (track.getFileId() == null) {
            throw new ResponseStatusException(NOT_FOUND, "Track has no local audio file");
        }
        MediaFile file = mediaFiles.findById(track.getFileId())
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Media file not found"));
        AudioAnalysisJob job = jobService.current(file.getId(), file.getContentHash()).orElse(null);
        AnalysisResponse response = job == null
                ? new AnalysisResponse(file.getId(), file.getContentHash(), properties.getAnalysisVersion(),
                        AudioAnalysisJob.Status.PENDING, 0, null, null, null, null, null)
                : toResponse(job);
        if (response.status() == AudioAnalysisJob.Status.PENDING
                || response.status() == AudioAnalysisJob.Status.PROCESSING) {
            return ResponseEntity.accepted().body(response);
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/analysis/status")
    public AnalysisQueueStatus getQueueStatus(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return jobService.statusForOwner(principal.userId());
    }

    private AnalysisResponse toResponse(AudioAnalysisJob job) {
        AudioAnalysisResult result = null;
        if (job.getResultJson() != null) {
            try {
                result = objectMapper.readValue(job.getResultJson(), AudioAnalysisResult.class);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Stored audio analysis result is invalid", e);
            }
        }
        return new AnalysisResponse(job.getMediaFileId(), job.getContentHash(), job.getAnalysisVersion(),
                job.getStatus(), job.getRetryCount(), job.getCreatedAt(), job.getStartedAt(),
                job.getCompletedAt(), job.getFailureMessage(), result);
    }

    public record AnalysisResponse(UUID mediaFileId, String contentHash, int analysisVersion,
            AudioAnalysisJob.Status status, int retryCount, Instant createdAt, Instant startedAt,
            Instant completedAt, String failureMessage, AudioAnalysisResult result) { }

    public record AnalysisQueueStatus(long total, long pending, long processing, long completed, long failed) { }
}