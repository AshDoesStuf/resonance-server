package com.ash.resonance.upload;

import com.ash.resonance.library.AudioMetadataExtractor;
import com.ash.resonance.library.MediaFile;
import com.ash.resonance.library.MediaFileRepository;
import com.ash.resonance.library.Track;
import com.ash.resonance.library.TrackArtworkService;
import com.ash.resonance.library.TrackRepository;
import com.ash.resonance.storage.FileStorageService;
import com.ash.resonance.upload.dto.CompleteUploadRequest;
import com.ash.resonance.upload.dto.CreateUploadRequest;
import com.ash.resonance.upload.dto.CreateUploadResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.springframework.http.HttpStatus.*;

@Service
public class UploadService {

	/**
	 * 4 MB: big enough to be efficient, small enough that a retry doesn't resend
	 * much.
	 */
	public static final int CHUNK_SIZE_BYTES = 4 * 1024 * 1024;

	private final UploadRepository uploadRepository;
	private final MediaFileRepository mediaFileRepository;
	private final TrackRepository trackRepository;
	private final FileStorageService storage;
	private final AudioMetadataExtractor metadataExtractor;
	private final TrackArtworkService artworkService;

	public UploadService(UploadRepository uploadRepository,
			MediaFileRepository mediaFileRepository,
			TrackRepository trackRepository,
			FileStorageService storage,
			AudioMetadataExtractor metadataExtractor,
			TrackArtworkService artworkService) {
		this.uploadRepository = uploadRepository;
		this.mediaFileRepository = mediaFileRepository;
		this.trackRepository = trackRepository;
		this.storage = storage;
		this.metadataExtractor = metadataExtractor;
		this.artworkService = artworkService;
	}

	@Transactional
	public CreateUploadResponse create(UUID userId, UUID deviceId, CreateUploadRequest request) {
		String hash = request.declaredHash().toLowerCase();

		String originalHash = request.originalHash() == null ? null : request.originalHash().toLowerCase();
		String identity = originalHash != null ? originalHash : hash;

		// Only a dedup hit if the bytes are really there; otherwise accept a fresh copy
		Optional<MediaFile> existing = mediaFileRepository.findByContentHash(identity);
		if (existing.isPresent() && Files.exists(storage.resolve(existing.get().getStoragePath()))) {
			Track track = createTrackForFile(existing.get(), userId, request.title(), request.artist(),
								request.album(), request.videoId());

			Upload upload = new Upload(userId, deviceId, hash, request.declaredSize(), CHUNK_SIZE_BYTES,
								request.mimeType(), request.title(), request.artist(), request.album(), request.videoId(),
								request.extension());
			upload.setStatus(Upload.Status.DEDUP_HIT);
			upload.recordChunk(request.declaredSize());
			upload.setResultingTrackId(track.getId());
			upload.markCompleted();
			uploadRepository.save(upload);

			return new CreateUploadResponse(upload.getId(), CHUNK_SIZE_BYTES, true, track.getId());
		}

		Upload upload = new Upload(userId, deviceId, hash, request.declaredSize(), CHUNK_SIZE_BYTES,
								request.mimeType(), request.title(), request.artist(), request.album(), request.videoId(),
								request.extension());
		upload.setTempPath(storage.tempPathFor(upload.getId()).toString());
		upload.setOriginalHash(originalHash);
		uploadRepository.save(upload);

		return new CreateUploadResponse(upload.getId(), CHUNK_SIZE_BYTES, false, null);
	}

	/**
	 * Writes one chunk at its fixed offset (chunkNumber * chunkSize). Idempotent:
	 * resending the same chunk number overwrites the same byte range, so a
	 * retried request after a dropped connection is always safe.
	 */
	@Transactional
	public void writeChunk(UUID userId, UUID uploadId, int chunkNumber, byte[] data) {
		Upload upload = requireInProgress(userId, uploadId);
		long offset = (long) chunkNumber * upload.getChunkSize();

		try (RandomAccessFile raf = new RandomAccessFile(upload.getTempPath(), "rw")) {
			raf.seek(offset);
			raf.write(data);
		} catch (IOException e) {
			throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to write chunk", e);
		}

		upload.recordChunk(offset + data.length);
		uploadRepository.save(upload);
	}

	@Transactional
	public CompleteUploadRequest.Response complete(UUID userId, UUID uploadId, CompleteUploadRequest request) {
		Upload upload = uploadRepository.findByIdAndUserId(uploadId, userId)
				.orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Upload not found"));

		if (upload.getStatus() == Upload.Status.DEDUP_HIT) {
			// Already resolved at create-time — idempotent replay of /complete is a no-op.
			return new CompleteUploadRequest.Response(upload.getResultingTrackId(), true);
		}
		if (upload.getStatus() != Upload.Status.IN_PROGRESS) {
			throw new ResponseStatusException(CONFLICT, "Upload is not in progress: " + upload.getStatus());
		}

		Path tempFile = Path.of(upload.getTempPath());
		if (!Files.exists(tempFile)) {
			throw new ResponseStatusException(BAD_REQUEST, "No chunks received for this upload");
		}

		String actualHash;
		long actualSize;
		try {
			actualHash = storage.sha256Hex(tempFile);
			actualSize = Files.size(tempFile);
		} catch (IOException e) {
			throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to hash upload", e);
		}

		String claimedHash = request.sha256().toLowerCase();
		boolean hashesAgree = actualHash.equals(upload.getDeclaredHash()) && actualHash.equals(claimedHash);

		if (!hashesAgree) {
			storage.deleteQuietly(tempFile);
			upload.setStatus(Upload.Status.FAILED);
			uploadRepository.save(upload);
			throw new ResponseStatusException(UNPROCESSABLE_ENTITY,
					"Hash mismatch: declared=%s claimed=%s actual=%s".formatted(
							upload.getDeclaredHash(), claimedHash, actualHash));
		}

		// Re-check for a concurrent dedup winner — two uploads of the same file
		// completing at the same moment is a real race, handled below either way.
		// actualHash proved the transfer; identity is what the library knows the song by
		String identity = upload.getOriginalHash() != null ? upload.getOriginalHash() : actualHash;
		Optional<MediaFile> existing = mediaFileRepository.findByContentHash(identity);
		MediaFile file;
		boolean dedupHit;

		if (existing.isPresent()) {
			file = existing.get();
			if (Files.exists(storage.resolve(file.getStoragePath()))) {
				storage.deleteQuietly(tempFile);
			} else {
				// The stored file was lost: restore it, keeping the same track
				try {
					storage.moveIntoLibrary(tempFile, file.getStoragePath());
				} catch (IOException e) {
					throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to restore file", e);
				}
				file.setSizeBytes(actualSize);
				mediaFileRepository.save(file);
			}
			dedupHit = true;
		} else {
			String extension = upload.getExtension();
			if (extension == null || extension.isEmpty()) {
				extension = storage.extensionFor(upload.getMimeType());
			}
			String relativePath = storage.relativeMusicPath(identity, extension);
			try {
				storage.moveIntoLibrary(tempFile, relativePath);
			} catch (IOException e) {
				throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to store upload", e);
			}
			try {
				file = mediaFileRepository
						.saveAndFlush(new MediaFile(identity, actualSize, upload.getMimeType(), relativePath));
				dedupHit = false;
			} catch (DataIntegrityViolationException raceLost) {
				// Another request won the unique-content_hash race between our
				// check and our insert — fall back to its row; our own moved
				// file was already discarded as a no-op duplicate destination.
				file = mediaFileRepository.findByContentHash(identity)
						.orElseThrow(() -> raceLost);
				dedupHit = true;
			}
		}

				Track track = createTrackForFile(file, userId, upload.getTitle(), upload.getArtist(), upload.getAlbum(),
								upload.getVideoId());

		upload.setStatus(Upload.Status.COMPLETED);
		upload.setResultingTrackId(track.getId());
		upload.markCompleted();
		uploadRepository.save(upload);

		return new CompleteUploadRequest.Response(track.getId(), dedupHit);
	}

	@Transactional
	public void abort(UUID userId, UUID uploadId) {
		Upload upload = uploadRepository.findByIdAndUserId(uploadId, userId)
				.orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Upload not found"));

		if (upload.getStatus() == Upload.Status.COMPLETED || upload.getStatus() == Upload.Status.DEDUP_HIT) {
			throw new ResponseStatusException(CONFLICT, "Upload already completed");
		}

		if (upload.getTempPath() != null) {
			storage.deleteQuietly(Path.of(upload.getTempPath()));
		}
		upload.setStatus(Upload.Status.ABORTED);
		uploadRepository.save(upload);
	}

	private Track createTrackForFile(
			MediaFile file,
			UUID ownerId,
			String title,
			String artist,
			String album,
			String videoId) {

		Optional<Track> existing = trackRepository.findFirstByOwnerIdAndFileIdAndDeletedAtIsNull(
				ownerId,
				file.getId());

		if (existing.isPresent()) {
			Track track = existing.get();
			boolean changed = false;
			if (track.getExternalId() == null && videoId != null && !videoId.isBlank()) {
				track.setExternalId(videoId);
				changed = true;
			}
			if (track.getArtworkFileId() == null) {
				UUID fetchedArtworkId = artworkService.cacheYoutubeArtwork(videoId);
				if (fetchedArtworkId != null) {
					track.setArtworkFileId(fetchedArtworkId);
					changed = true;
				}
			}
			if (changed) {
				track.touch();
				return trackRepository.save(track);
			}
			return track;
		}

		Integer trackNumber = null;
		String genre = null;
		UUID artworkFileId = null;

		Optional<AudioMetadataExtractor.ExtractedMetadata> extracted = metadataExtractor
				.extract(storage.resolve(file.getStoragePath()));

		if (extracted.isPresent()) {
			AudioMetadataExtractor.ExtractedMetadata meta = extracted.get();

			if (meta.title() != null)
				title = meta.title();
			if (meta.artist() != null)
				artist = meta.artist();
			if (meta.album() != null)
				album = meta.album();
			trackNumber = meta.trackNumber();
			genre = meta.genre();

			// Only backfill the MediaFile's own audio properties the first time —
			// deterministic given the same content hash, so no point re-writing on every
			// reuse.
			if (file.getDurationMs() == null && file.getAudioCodec() == null) {
				file.setAudioProperties(meta.codec(), meta.bitrateKbps(), meta.durationMs());
				mediaFileRepository.save(file);
			}

			if (meta.hasArtwork()) {
				artworkFileId = artworkService.storeArtwork(meta.artworkBytes(), meta.artworkMimeType());
			}
		}
		if (artworkFileId == null) {
			artworkFileId = artworkService.cacheYoutubeArtwork(videoId);
		}

		Track track = new Track(file.getId(), ownerId, title, artist, album);
		track.setExternalId(videoId);
		track.setTrackNumber(trackNumber);
		track.setGenre(genre);
		track.setArtworkFileId(artworkFileId);
		if (extracted.isPresent()) {
			track.setDurationMs(extracted.get().durationMs());
		}

		return trackRepository.save(track);
	}

	private Upload requireInProgress(UUID userId, UUID uploadId) {
		Upload upload = uploadRepository.findByIdAndUserId(uploadId, userId)
				.orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Upload not found"));
		if (upload.getStatus() != Upload.Status.IN_PROGRESS) {
			throw new ResponseStatusException(CONFLICT, "Upload is not in progress: " + upload.getStatus());
		}
		return upload;
	}
}