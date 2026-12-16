package com.ash.resonance.playlist.dto;

import java.util.UUID;

public record PlaylistTrackResponse(
        UUID playlistTrackId,
        int position,
        UUID id,
        String title,
        String artist,
        String album,
        Long durationMs,
        String contentHash,
        String videoId) {

    public static PlaylistTrackResponse from(PlaylistTrackProjection p) {
        return new PlaylistTrackResponse(
                p.playlistTrackId(),
                p.position(),
                p.trackId(),
                p.title(),
                p.artist(),
                p.album(),
                p.durationMs(),
                p.contentHash(),
                p.videoId());
    }
}
