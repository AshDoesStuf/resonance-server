package com.ash.resonance.playlist;

import com.ash.resonance.common.UuidV7;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Membership row. Duplicates are allowed on purpose — the same track can appear
 * more than once in a playlist — so there's no unique constraint on
 * (playlist_id, track_id). Position is also not unique-constrained: reorders
 * rewrite the whole block, which would trip a non-deferrable unique index
 * mid-update.
 */
@Entity
@Table(name = "playlist_tracks", indexes = {
        @Index(name = "idx_playlist_tracks_playlist_pos", columnList = "playlist_id, position"),
        @Index(name = "idx_playlist_tracks_track", columnList = "track_id")
})
public class PlaylistTrack {

    @Id
    private UUID id;

    @Column(name = "playlist_id", nullable = false)
    private UUID playlistId;

    @Column(name = "track_id", nullable = false)
    private UUID trackId;

    @Column(nullable = false)
    private int position;

    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt = Instant.now();

    protected PlaylistTrack() {
        // JPA
    }

    public PlaylistTrack(UUID playlistId, UUID trackId, int position) {
        this.id = UuidV7.generate();
        this.playlistId = playlistId;
        this.trackId = trackId;
        this.position = position;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPlaylistId() {
        return playlistId;
    }

    public UUID getTrackId() {
        return trackId;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public Instant getAddedAt() {
        return addedAt;
    }
}
