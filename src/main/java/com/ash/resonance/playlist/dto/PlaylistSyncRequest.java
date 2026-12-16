package com.ash.resonance.playlist.dto;

import java.util.List;

public class PlaylistSyncRequest {
  private String clientPlaylistId;
  private String name;
  private List<String> contentHashes; // ordered, defines track order

  public void setClientPlaylistId(String clientPlaylistId) {
    this.clientPlaylistId = clientPlaylistId;
  }

  public void setContentHashes(List<String> contentHashes) {
    this.contentHashes = contentHashes;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getName() {
    return name;
  }

  public String getClientPlaylistId() {
    return clientPlaylistId;
  }

  public List<String> getContentHashes() {
    return contentHashes;
  }
}
