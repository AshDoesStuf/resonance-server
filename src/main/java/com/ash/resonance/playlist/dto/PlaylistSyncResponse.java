package com.ash.resonance.playlist.dto;

import java.util.UUID;

public class PlaylistSyncResponse {
  private UUID playlistId;
  private boolean created; // false = updated existing
  private int tracksSynced;
  private int tracksSkipped;

  public UUID getPlaylistId() {
    return playlistId;
  }

  public int getTracksSkipped() {
    return tracksSkipped;
  }

  public int getTracksSynced() {
    return tracksSynced;
  }

  public boolean isCreated() {
    return created;
  }

  public void setCreated(boolean created) {
    this.created = created;
  }

  public void setPlaylistId(UUID playlistId) {
    this.playlistId = playlistId;
  }

  public void setTracksSkipped(int tracksSkipped) {
    this.tracksSkipped = tracksSkipped;
  }

  public void setTracksSynced(int tracksSynced) {
    this.tracksSynced = tracksSynced;
  }

}
