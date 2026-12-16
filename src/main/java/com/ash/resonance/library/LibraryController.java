package com.ash.resonance.library;

import com.ash.resonance.auth.AuthenticatedPrincipal;
import com.ash.resonance.library.dto.LibraryTrackProjection;
import com.ash.resonance.library.dto.TrackHashCheckRequest;
import com.ash.resonance.library.dto.TrackHashCheckResponse;
import com.ash.resonance.library.dto.TrackPageResponse;
import com.ash.resonance.library.dto.TrackResponse;
import com.ash.resonance.library.dto.TrackVideoMetadataRequest;
import com.ash.resonance.library.dto.TrackVideoMetadataResponse;
import com.ash.resonance.storage.FileStorageService;

import jakarta.validation.Valid;

import org.springframework.core.io.FileSystemResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@Valid
@RequestMapping("/api/v1/library")
public class LibraryController {

	private static final int DEFAULT_PAGE_SIZE = 200;
	private static final int MAX_PAGE_SIZE = 500;

	private final TrackRepository trackRepository;
	private final MediaFileRepository mediaFileRepository;
	private final FileStorageService storage;
	private final LibraryService libraryService;

	public LibraryController(
			TrackRepository trackRepository,
			MediaFileRepository mediaFileRepository,
			FileStorageService storage,
			LibraryService libraryService) {

		this.trackRepository = trackRepository;
		this.mediaFileRepository = mediaFileRepository;
		this.storage = storage;
		this.libraryService = libraryService;
	}

	@GetMapping("/tracks")
	public TrackPageResponse listTracks(@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@RequestParam(required = false) String since,
			@RequestParam(required = false) Integer limit) {
		SyncCursor cursor = SyncCursor.decode(since);
		int pageSize = Math.min(limit == null ? DEFAULT_PAGE_SIZE : limit, MAX_PAGE_SIZE);

		// Fetch one extra row to know whether there's a next page without a second
		// query.
		List<LibraryTrackProjection> page = trackRepository.findLibraryPageSinceCursor(
				principal.userId(),
				cursor.updatedAt(),
				cursor.id(),
				PageRequest.of(0, pageSize + 1));
		boolean hasMore = page.size() > pageSize;

		List<LibraryTrackProjection> trimmed = hasMore
				? page.subList(0, pageSize)
				: page;

		String nextCursor = trimmed.isEmpty()
				? since
				: SyncCursor.of(
						trimmed.get(trimmed.size() - 1).updatedAt(),
						trimmed.get(trimmed.size() - 1).id()).encode();

		List<TrackResponse> tracks = trimmed.stream()
				.map(t -> new TrackResponse(
						t.id(),
						t.title(),
						t.artist(),
						t.album(),
						t.durationMs(),
						t.contentHash(),
						t.videoId(),
						t.deletedAt() != null
								? t.deletedAt().toString()
									: null,
						t.genre()))
				.toList();

		return new TrackPageResponse(
				tracks,
				nextCursor,
				hasMore);
	}

	@GetMapping("/tracks/{id}")
	public TrackResponse getTrack(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID id) {
		return TrackResponse.from(requireOwnedTrack(principal, id), null);
	}

	@GetMapping("/tracks/{id}/artwork")
	public ResponseEntity<FileSystemResource> getArtwork(@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id) {
		Track track = requireOwnedTrack(principal, id);
		UUID artworkFileId = libraryService.cacheArtworkIfMissing(track);
		if (artworkFileId == null) {
			throw new ResponseStatusException(NOT_FOUND, "Track has no artwork");
		}
		MediaFile artFile = mediaFileRepository.findById(artworkFileId)
				.orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Artwork file not found"));
		Path artworkPath = storage.resolve(artFile.getStoragePath());
		if (!Files.isRegularFile(artworkPath) || !Files.isReadable(artworkPath)) {
			throw new ResponseStatusException(NOT_FOUND, "Artwork file is missing");
		}

		return ResponseEntity.ok()
				.contentType(resolveArtworkMediaType(artFile.getMimeType(), artworkPath))
				.body(new FileSystemResource(artworkPath));
	}

	@DeleteMapping("/tracks/{id}")
	public ResponseEntity<Void> deleteTrack(@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id) {
		Track track = requireOwnedTrack(principal, id);
		track.softDelete();
		trackRepository.save(track);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/tracks/check")
	public TrackHashCheckResponse checkHashes(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@Valid @RequestBody TrackHashCheckRequest request) {

		return libraryService.checkHashes(
				principal.userId(),
				request.hashes());
	}

	@PostMapping("/tracks/metadata")
	public TrackVideoMetadataResponse updateVideoMetadata(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@Valid @RequestBody TrackVideoMetadataRequest request) {

		return libraryService.updateVideoMetadata(principal.userId(), request.tracks());
	}

	private Track requireOwnedTrack(AuthenticatedPrincipal principal, UUID id) {
		Track track = trackRepository.findById(id)
				.orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Track not found"));
		if (!track.getOwnerId().equals(principal.userId())) {
			throw new ResponseStatusException(FORBIDDEN, "Not your track");
		}
		return track;
	}

	private MediaType resolveArtworkMediaType(String mimeType, Path artworkPath) {
		if (mimeType != null && !mimeType.isBlank()) {
			try {
				MediaType mediaType = MediaType.parseMediaType(mimeType);
				if ("image".equals(mediaType.getType())) {
					return mediaType;
				}
			} catch (IllegalArgumentException ignored) {
				// Infer the image type from the file when stored metadata is malformed.
			}
		}

		try (InputStream input = Files.newInputStream(artworkPath)) {
			byte[] header = input.readNBytes(12);
			if (header.length >= 3 && header[0] == (byte) 0xff
					&& header[1] == (byte) 0xd8 && header[2] == (byte) 0xff) {
				return MediaType.IMAGE_JPEG;
			}
			if (header.length >= 8 && header[0] == (byte) 0x89
					&& header[1] == 0x50 && header[2] == 0x4e && header[3] == 0x47) {
				return MediaType.IMAGE_PNG;
			}
			if (header.length >= 12 && header[0] == 'R' && header[1] == 'I'
					&& header[2] == 'F' && header[3] == 'F' && header[8] == 'W'
					&& header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
				return MediaType.parseMediaType("image/webp");
			}
			if (header.length >= 6 && header[0] == 'G' && header[1] == 'I'
					&& header[2] == 'F' && header[3] == '8'
					&& (header[4] == '7' || header[4] == '9') && header[5] == 'a') {
				return MediaType.parseMediaType("image/gif");
			}
		} catch (IOException ignored) {
			// The file was checked before inference; a concurrent removal is handled below.
		}

		return MediaType.APPLICATION_OCTET_STREAM;
	}
}