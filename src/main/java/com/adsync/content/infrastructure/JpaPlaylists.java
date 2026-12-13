package com.adsync.content.infrastructure;

import com.adsync.content.domain.MediaFormat.Type;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaPlaylists extends JpaRepository<PlaylistEntity, UUID> {
  @Query(
      """
      select p as playlist, i as item, m.originalName as originalName, m.mediaType as mediaType
      from PlaylistEntity p
      left join PlaylistItemEntity i on i.playlist = p
      left join MediaAssetEntity m on m.id = i.mediaAssetId
      where p.id = :id
      order by i.position
      """)
  List<DetailRow> findDetailRows(@Param("id") UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select playlist from PlaylistEntity playlist where playlist.id = :id")
  Optional<PlaylistEntity> lockById(@Param("id") UUID id);

  interface DetailRow {
    PlaylistEntity getPlaylist();

    PlaylistItemEntity getItem();

    String getOriginalName();

    Type getMediaType();
  }
}
