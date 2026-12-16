package com.ash.resonance.playlist.dto;

import java.util.UUID;

public record PlaylistTrackProjection(
        UUID playlistTrackId,
        int position,
        UUID trackId,
        String title,
        String artist,
        String album,
        Long durationMs,
        String contentHash,
        String videoId) {
}
