package com.adsync.content.application;

import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface Playlists {
  void create(Playlist playlist);

  boolean existsById(UUID id);

  Page<Playlist> findAll(Pageable page);

  Optional<Detail> findDetail(UUID id);

  Optional<Detail> findDetailForUpdate(UUID id);

  void updateItems(Detail detail);
}
