package com.adsync.content.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaPlaylistItems extends JpaRepository<PlaylistItemEntity, UUID> {
  List<PlaylistItemEntity> findAllByPlaylist_Id(UUID playlistId);
}
