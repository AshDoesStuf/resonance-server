package com.ash.resonance.library;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ash.resonance.library.dto.TrackHashCheckResponse;
import com.ash.resonance.storage.FileStorageService;
import com.ash.resonance.library.dto.TrackHashProjection;
import com.ash.resonance.library.dto.TrackVideoMetadataRequest;
import com.ash.resonance.library.dto.TrackVideoMetadataResponse;

import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Service
public class LibraryService {

  private final TrackRepository trackRepository;
  private final TrackArtworkService artworkService;

  private final MediaFileRepository mediaFileRepository;
  private final FileStorageService storage;

  public LibraryService(TrackRepository trackRepository, TrackArtworkService artworkService,
      MediaFileRepository mediaFileRepository, FileStorageService storage) {
    this.mediaFileRepository = mediaFileRepository;
    this.storage = storage;
    this.trackRepository = trackRepository;
    this.artworkService = artworkService;
  }

  public TrackHashCheckResponse checkHashes(
      UUID ownerId,
      List<String> hashes) {

    if (hashes == null || hashes.isEmpty()) {
      return new TrackHashCheckResponse(List.of());
    }

    List<String> normalized = hashes.stream()
        .filter(Objects::nonNull)
        .map(String::trim)
        .map(String::toLowerCase)
        .filter(hash -> hash.matches("[0-9a-f]{64}"))
        .distinct()
        .toList();

    if (normalized.isEmpty()) {
      return new TrackHashCheckResponse(List.of());
    }

    List<TrackHashProjection> existing = trackRepository.findActiveTrackHashes(
        ownerId,
        normalized);

    Map<String, UUID> existingByHash = new HashMap<>();

    for (TrackHashProjection result : existing) {
      // A database row without its file counts as missing, so the client re-uploads it
      boolean onDisk = mediaFileRepository.findByContentHash(result.contentHash())
          .map(file -> Files.exists(storage.resolve(file.getStoragePath())))
          .orElse(false);
      if (!onDisk) continue;
      existingByHash.put(
          result.contentHash(),
          result.trackId());
    }

    List<TrackHashCheckResponse.HashResult> results = normalized.stream()
        .map(hash -> {
          UUID trackId = existingByHash.get(hash);

          return new TrackHashCheckResponse.HashResult(
              hash,
              trackId != null,
              trackId);
        })
        .toList();

    return new TrackHashCheckResponse(results);
  }

  public TrackVideoMetadataResponse updateVideoMetadata(
      UUID ownerId,
      List<TrackVideoMetadataRequest.TrackVideoMetadata> updates) {

    Map<String, String> videoIdsByHash = new LinkedHashMap<>();
    for (TrackVideoMetadataRequest.TrackVideoMetadata update : updates) {
      String hash = update.contentHash().toLowerCase();
      String previousVideoId = videoIdsByHash.putIfAbsent(hash, update.videoId());
      if (previousVideoId != null && !previousVideoId.equals(update.videoId())) {
        throw new ResponseStatusException(BAD_REQUEST, "Conflicting video IDs for content hash");
      }
    }

    int updated = 0;
    int skipped = 0;
    int artworkCached = 0;
    for (Map.Entry<String, String> entry : videoIdsByHash.entrySet()) {
      List<Track> tracks = trackRepository.findAllByFileContentHashAndOwner(entry.getKey(), ownerId);
      if (tracks.isEmpty()) {
        skipped++;
        continue;
      }
      for (Track track : tracks) {
        boolean changed = false;
        if (!Objects.equals(track.getExternalId(), entry.getValue())) {
          track.setExternalId(entry.getValue());
          changed = true;
        }
        UUID artworkFileId = artworkService.cacheYoutubeArtwork(entry.getValue());
        if (artworkFileId != null && !Objects.equals(track.getArtworkFileId(), artworkFileId)) {
          track.setArtworkFileId(artworkFileId);
          artworkCached++;
          changed = true;
        }
        if (changed) {
          track.touch();
          trackRepository.save(track);
          updated++;
        }
      }
    }

    return new TrackVideoMetadataResponse(updated, skipped, artworkCached);
  }

  public UUID cacheArtworkIfMissing(Track track) {
    if (track.getArtworkFileId() != null) {
      return track.getArtworkFileId();
    }

    UUID artworkFileId = artworkService.cacheYoutubeArtwork(track.getExternalId());
    if (artworkFileId == null) {
      return null;
    }

    track.setArtworkFileId(artworkFileId);
    track.touch();
    trackRepository.save(track);
    return artworkFileId;
  }
}
