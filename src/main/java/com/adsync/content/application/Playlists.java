package com.adsync.content.application;

import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface Playlists {
  void create(Playlist playlist);

  Optional<Playlist> findById(UUID id);

  Page<Playlist> findAllByCreatedBy(UUID createdBy, Pageable page);

  Optional<Detail> findDetail(UUID id);

  Optional<Playlist> findOwnedForUpdate(UUID id, UUID createdBy);

  Optional<Detail> findOwnedDetailForUpdate(UUID id, UUID createdBy);

  void updateMetadata(Playlist playlist);

  void updateItems(Detail detail);

  boolean deleteOwned(UUID id, UUID createdBy);
}
