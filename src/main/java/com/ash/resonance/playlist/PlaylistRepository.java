package com.ash.resonance.playlist;

import com.ash.resonance.playlist.dto.PlaylistSummaryProjection;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlaylistRepository extends JpaRepository<Playlist, UUID> {

  /**
   * Summaries for the playlist index, with the live track count folded in via a
   * correlated subquery so the list view doesn't need a second round trip per
   * playlist. Deleted tracks are excluded from the count but membership rows are
   * left alone — a soft-deleted track reappearing shouldn't lose its slot.
   */
  @Query("""
      select new com.ash.resonance.playlist.dto.PlaylistSummaryProjection(
          p.id,
          p.name,
          p.description,
          p.source,
          (select count(pt) from PlaylistTrack pt
             join Track t on t.id = pt.trackId
            where pt.playlistId = p.id
              and t.deletedAt is null),
          p.updatedAt,
          p.clientPlaylistId
      )
      from Playlist p
      where p.ownerId = :ownerId
        and p.deletedAt is null
      order by p.updatedAt desc
      """)
  List<PlaylistSummaryProjection> findSummariesByOwner(@Param("ownerId") UUID ownerId);

  Optional<Playlist> findByIdAndDeletedAtIsNull(UUID id);
  Optional<Playlist> findByOwnerIdAndClientPlaylistId(UUID ownerId, String clientPlaylistId);
}
