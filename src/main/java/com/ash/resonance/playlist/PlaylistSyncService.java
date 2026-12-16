package com.ash.resonance.playlist;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ash.resonance.library.Track;
import com.ash.resonance.library.TrackRepository;
import com.ash.resonance.playlist.Playlist.Source;
import com.ash.resonance.playlist.dto.PlaylistSyncRequest;
import com.ash.resonance.playlist.dto.PlaylistSyncResponse;

import jakarta.transaction.Transactional;

@Service
public class PlaylistSyncService {

  private final PlaylistRepository playlistRepository;
  private final PlaylistTrackRepository playlistTrackRepository;
  private final TrackRepository trackRepository;

  public PlaylistSyncService(PlaylistRepository playlistRepository, PlaylistTrackRepository playlistTrackRepository,
      TrackRepository trackRepository) {
    this.playlistRepository = playlistRepository;
    this.playlistTrackRepository = playlistTrackRepository;
    this.trackRepository = trackRepository;
  }

  @Transactional
  public PlaylistSyncResponse sync(UUID ownerId, PlaylistSyncRequest req) {
    Playlist playlist = playlistRepository
        .findByOwnerIdAndClientPlaylistId(ownerId, req.getClientPlaylistId())
        .orElse(null);

    boolean created = playlist == null;

    if (created) {
      playlist = new Playlist(ownerId, req.getName());
      playlist.setClientPlaylistId(req.getClientPlaylistId());
      playlist.setSource(Playlist.Source.APP);
    }

    playlist.setName(req.getName());
    playlist = playlistRepository.save(playlist);

    // full replace, same pattern as the existing reorder endpoint
    playlistTrackRepository.deleteByPlaylistId(playlist.getId());

    int synced = 0, skipped = 0;
    int position = 0;
    for (String hash : req.getContentHashes()) {
      Optional<Track> track = trackRepository.findByFileContentHashAndOwner(hash, ownerId);
      if (track.isEmpty()) {
        skipped++;
        continue;
      }
      PlaylistTrack pt = new PlaylistTrack(playlist.getId(), track.get().getId(), position);
      playlistTrackRepository.save(pt);
      synced++;
      position++;
    }

    PlaylistSyncResponse resp = new PlaylistSyncResponse();
    resp.setPlaylistId(playlist.getId());
    resp.setCreated(created);
    resp.setTracksSynced(synced);
    resp.setTracksSkipped(skipped);
    return resp;
  }
}