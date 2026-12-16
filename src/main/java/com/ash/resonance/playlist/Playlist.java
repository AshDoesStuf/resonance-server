package com.ash.resonance.playlist;

import com.ash.resonance.common.UuidV7;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "playlists", indexes = {
        @Index(name = "idx_playlists_owner_active", columnList = "owner_id, deleted_at")
})
public class Playlist {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(nullable = false)
    private String name;

    private String description;

    /**
     * WEB playlists are created here; APP playlists arrive via the (future)
     * one-way Android import. Kept separate deliberately — nothing here is ever
     * pushed back to the app.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source = Source.WEB;

    /** The app's own playlist id, when this row came from an APP import. */
    @Column(name = "external_id")
    private String externalId;

    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "client_playlist_id")
    private String clientPlaylistId;

    protected Playlist() {
        // JPA
    }

    public Playlist(UUID ownerId, String name) {
        this.id = UuidV7.generate();
        this.ownerId = ownerId;
        this.name = name;
    }

    public enum Source {
        WEB, APP
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(UUID ownerId) {
      this.ownerId = ownerId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Source getSource() {
        return source;
    }

    public void setSource(Source source) {
        this.source = source;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public void setClientPlaylistId(String clientPlaylistId) {
        this.clientPlaylistId = clientPlaylistId;
    }

    public String getClientPlaylistId() {
      return clientPlaylistId;
    }

    public int getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void softDelete() {
        this.deletedAt = Instant.now();
        touch();
    }

    public void touch() {
        this.updatedAt = Instant.now();
        this.version++;
    }
}
