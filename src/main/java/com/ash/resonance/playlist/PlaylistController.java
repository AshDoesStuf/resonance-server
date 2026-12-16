package com.ash.resonance.playlist;

import com.ash.resonance.auth.AuthenticatedPrincipal;
import com.ash.resonance.playlist.dto.AddTrackRequest;
import com.ash.resonance.playlist.dto.CreatePlaylistRequest;
import com.ash.resonance.playlist.dto.PlaylistDetailResponse;
import com.ash.resonance.playlist.dto.PlaylistResponse;
import com.ash.resonance.playlist.dto.PlaylistSyncRequest;
import com.ash.resonance.playlist.dto.PlaylistSyncResponse;
import com.ash.resonance.playlist.dto.PlaylistTrackResponse;
import com.ash.resonance.playlist.dto.ReorderTracksRequest;
import com.ash.resonance.playlist.dto.UpdatePlaylistRequest;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.attribute.UserPrincipal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/playlists")
public class PlaylistController {

	private final PlaylistRepository playlistRepository;
	private final PlaylistTrackRepository playlistTrackRepository;
	private final PlaylistService playlistService;
	private final PlaylistSyncService playlistSyncService;

	public PlaylistController(
			PlaylistRepository playlistRepository,
			PlaylistTrackRepository playlistTrackRepository,
			PlaylistService playlistService, PlaylistSyncService playlistSyncService) {

		this.playlistRepository = playlistRepository;
		this.playlistTrackRepository = playlistTrackRepository;
		this.playlistService = playlistService;
		this.playlistSyncService = playlistSyncService;
	}

	@GetMapping
	public List<PlaylistResponse> list(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
		return playlistRepository.findSummariesByOwner(principal.userId())
				.stream()
				.map(PlaylistResponse::from)
				.toList();
	}

	@PostMapping
	public ResponseEntity<PlaylistResponse> create(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@Valid @RequestBody CreatePlaylistRequest request) {

		Playlist playlist = new Playlist(principal.userId(), request.name());
		playlist.setDescription(request.description());
		playlistRepository.save(playlist);

		return ResponseEntity
				.status(201)
				.body(PlaylistResponse.from(playlist, 0));
	}

	@GetMapping("/{id}")
	public PlaylistDetailResponse get(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id) {

		Playlist playlist = playlistService.requireOwnedPlaylist(principal.userId(), id);

		List<PlaylistTrackResponse> tracks = playlistTrackRepository.findContents(id)
				.stream()
				.map(PlaylistTrackResponse::from)
				.toList();

		return new PlaylistDetailResponse(
				PlaylistResponse.from(playlist, tracks.size()),
				tracks);
	}

	@PatchMapping("/{id}")
	public PlaylistResponse update(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id,
			@Valid @RequestBody UpdatePlaylistRequest request) {

		Playlist playlist = playlistService.requireOwnedPlaylist(principal.userId(), id);

		if (request.name() != null) {
			playlist.setName(request.name());
		}
		if (request.description() != null) {
			playlist.setDescription(request.description());
		}

		playlist.touch();
		playlistRepository.save(playlist);

		return PlaylistResponse.from(playlist, playlistTrackRepository.findContents(id).size());
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id) {

		playlistService.deletePlaylist(principal.userId(), id);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{id}/tracks")
	public ResponseEntity<Void> addTrack(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id,
			@Valid @RequestBody AddTrackRequest request) {

		playlistService.addTrack(principal.userId(), id, request.trackId(), request.position());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{id}/tracks/{playlistTrackId}")
	public ResponseEntity<Void> removeTrack(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id,
			@PathVariable UUID playlistTrackId) {

		playlistService.removeTrack(principal.userId(), id, playlistTrackId);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/{id}/tracks/order")
	public ResponseEntity<Void> reorder(
			@AuthenticationPrincipal AuthenticatedPrincipal principal,
			@PathVariable UUID id,
			@Valid @RequestBody ReorderTracksRequest request) {

		playlistService.reorder(principal.userId(), id, request.playlistTrackIds());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/sync")
	public ResponseEntity<PlaylistSyncResponse> syncPlaylist(
			@AuthenticationPrincipal AuthenticatedPrincipal user,
			@RequestBody PlaylistSyncRequest req) {
		return ResponseEntity.ok(playlistSyncService.sync(user.userId(), req));
	}
}
