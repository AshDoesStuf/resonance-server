package com.ash.resonance.playlist.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.UUID;

/**
 * Full reorder: the complete set of playlistTrackIds in their new order. Must
 * match the playlist's current membership exactly — partial lists are rejected
 * rather than silently dropping rows.
 */
public record ReorderTracksRequest(
        @NotEmpty List<UUID> playlistTrackIds) {
}
