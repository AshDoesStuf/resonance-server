package com.ash.resonance.playlist.dto;

import com.ash.resonance.playlist.Playlist;
import java.time.Instant;
import java.util.UUID;

public record PlaylistSummaryProjection(
		UUID id,
		String name,
		String description,
		Playlist.Source source,
		long trackCount,
		Instant updatedAt, String clientPlaylistId) {
}
