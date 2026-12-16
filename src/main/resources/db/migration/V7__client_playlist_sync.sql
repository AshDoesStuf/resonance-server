ALTER TABLE playlists ADD COLUMN client_playlist_id VARCHAR(64);
CREATE UNIQUE INDEX idx_playlists_owner_client_id
    ON playlists (owner_id, client_playlist_id)
    WHERE client_playlist_id IS NOT NULL;