package com.ash.resonance.playlist;

import com.ash.resonance.playlist.dto.PlaylistTrackProjection;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlaylistTrackRepository extends JpaRepository<PlaylistTrack, UUID> {

  /**
   * Playlist contents joined through to track metadata, same projection shape as
   * the library page so the web client can reuse its row renderer.
   */
  @Query("""
      select new com.ash.resonance.playlist.dto.PlaylistTrackProjection(
          pt.id,
          pt.position,
          t.id,
          t.title,
          t.artist,
          t.album,
          t.durationMs,
          f.contentHash,
          t.externalId
      )
      from PlaylistTrack pt
      join Track t on t.id = pt.trackId
      join MediaFile f on f.id = t.fileId
      where pt.playlistId = :playlistId
        and t.deletedAt is null
      order by pt.position asc
      """)
  List<PlaylistTrackProjection> findContents(@Param("playlistId") UUID playlistId);

  List<PlaylistTrack> findByPlaylistIdOrderByPositionAsc(UUID playlistId);

  Optional<PlaylistTrack> findByIdAndPlaylistId(UUID id, UUID playlistId);

  @Query("""
      select coalesce(max(pt.position), -1) + 1
      from PlaylistTrack pt
      where pt.playlistId = :playlistId
      """)
  int findNextPosition(@Param("playlistId") UUID playlistId);

  /** Opens a gap at :from so an insert-at-position doesn't collide. */
  @Modifying
  @Query("""
      update PlaylistTrack pt
         set pt.position = pt.position + 1
       where pt.playlistId = :playlistId
         and pt.position >= :from
      """)
  void shiftPositionsFrom(@Param("playlistId") UUID playlistId, @Param("from") int from);

  /** Closes the gap left by a removal so positions stay contiguous. */
  @Modifying
  @Query("""
      update PlaylistTrack pt
         set pt.position = pt.position - 1
       where pt.playlistId = :playlistId
         and pt.position > :from
      """)
  void compactPositionsAfter(@Param("playlistId") UUID playlistId, @Param("from") int from);

  @Modifying
  @Query("delete from PlaylistTrack pt where pt.playlistId = :playlistId")
  void deleteByPlaylistId(@Param("playlistId") UUID playlistId);
}
