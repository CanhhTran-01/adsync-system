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
      select new com.adsync.content.infrastructure.JpaPlaylists$DetailRow(
        p, i, m.originalName, m.mediaType)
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

  record DetailRow(
      PlaylistEntity playlist, PlaylistItemEntity item, String originalName, Type mediaType) {}
}
