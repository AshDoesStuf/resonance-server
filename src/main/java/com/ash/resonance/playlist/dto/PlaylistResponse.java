package com.ash.resonance.playlist.dto;

import com.ash.resonance.playlist.Playlist;

import java.util.UUID;

public record PlaylistResponse(
        UUID id,
        String name,
        String description,
        String source,
        long trackCount,
        String updatedAt) {

    public static PlaylistResponse from(PlaylistSummaryProjection p) {
        return new PlaylistResponse(
                p.id(),
                p.name(),
                p.description(),
                p.source().name(),
                p.trackCount(),
                p.updatedAt().toString());
    }

    public static PlaylistResponse from(Playlist p, long trackCount) {
        return new PlaylistResponse(
                p.getId(),
                p.getName(),
                p.getDescription(),
                p.getSource().name(),
                trackCount,
                p.getUpdatedAt().toString());
    }
}
