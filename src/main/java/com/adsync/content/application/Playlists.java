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

  Optional<Detail> findOwnedDetailForUpdate(UUID id, UUID createdBy);

  void updateItems(Detail detail);
}
