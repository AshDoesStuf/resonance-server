package com.ash.resonance.playlist;

import com.ash.resonance.library.Track;
import com.ash.resonance.library.TrackRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY;

@Service
public class PlaylistService {

    private final PlaylistRepository playlistRepository;
    private final PlaylistTrackRepository playlistTrackRepository;
    private final TrackRepository trackRepository;

    public PlaylistService(
            PlaylistRepository playlistRepository,
            PlaylistTrackRepository playlistTrackRepository,
            TrackRepository trackRepository) {

        this.playlistRepository = playlistRepository;
        this.playlistTrackRepository = playlistTrackRepository;
        this.trackRepository = trackRepository;
    }

    public Playlist requireOwnedPlaylist(UUID ownerId, UUID playlistId) {
        Playlist playlist = playlistRepository.findByIdAndDeletedAtIsNull(playlistId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Playlist not found"));
        if (!playlist.getOwnerId().equals(ownerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Not your playlist");
        }
        return playlist;
    }

    @Transactional
    public PlaylistTrack addTrack(UUID ownerId, UUID playlistId, UUID trackId, Integer position) {
        Playlist playlist = requireOwnedPlaylist(ownerId, playlistId);

        Track track = trackRepository.findById(trackId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Track not found"));
        if (!track.getOwnerId().equals(ownerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Not your track");
        }
        if (track.isDeleted()) {
            throw new ResponseStatusException(NOT_FOUND, "Track has been deleted");
        }

        int target;
        if (position == null) {
            target = playlistTrackRepository.findNextPosition(playlistId);
        } else {
            target = Math.min(position, playlistTrackRepository.findNextPosition(playlistId));
            playlistTrackRepository.shiftPositionsFrom(playlistId, target);
        }

        PlaylistTrack membership = playlistTrackRepository.save(
                new PlaylistTrack(playlistId, trackId, target));

        playlist.touch();
        playlistRepository.save(playlist);

        return membership;
    }

    @Transactional
    public void removeTrack(UUID ownerId, UUID playlistId, UUID playlistTrackId) {
        Playlist playlist = requireOwnedPlaylist(ownerId, playlistId);

        PlaylistTrack membership = playlistTrackRepository
                .findByIdAndPlaylistId(playlistTrackId, playlistId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Track not in this playlist"));

        int freedPosition = membership.getPosition();

        playlistTrackRepository.delete(membership);
        playlistTrackRepository.compactPositionsAfter(playlistId, freedPosition);

        playlist.touch();
        playlistRepository.save(playlist);
    }

    /**
     * Full reorder. Rejects anything that isn't an exact permutation of current
     * membership, so a stale client can't silently drop rows by sending a short
     * list.
     */
    @Transactional
    public void reorder(UUID ownerId, UUID playlistId, List<UUID> orderedIds) {
        Playlist playlist = requireOwnedPlaylist(ownerId, playlistId);

        List<PlaylistTrack> current = playlistTrackRepository.findByPlaylistIdOrderByPositionAsc(playlistId);

        Set<UUID> currentIds = current.stream()
                .map(PlaylistTrack::getId)
                .collect(Collectors.toCollection(HashSet::new));

        if (orderedIds.size() != currentIds.size() || !currentIds.containsAll(orderedIds)) {
            throw new ResponseStatusException(
                    UNPROCESSABLE_ENTITY,
                    "Reorder must list every current playlist track exactly once");
        }

        Map<UUID, PlaylistTrack> byId = current.stream()
                .collect(Collectors.toMap(PlaylistTrack::getId, Function.identity()));

        for (int i = 0; i < orderedIds.size(); i++) {
            byId.get(orderedIds.get(i)).setPosition(i);
        }

        playlistTrackRepository.saveAll(current);

        playlist.touch();
        playlistRepository.save(playlist);
    }

    @Transactional
    public void deletePlaylist(UUID ownerId, UUID playlistId) {
        Playlist playlist = requireOwnedPlaylist(ownerId, playlistId);
        playlist.softDelete();
        playlistRepository.save(playlist);
    }
}
