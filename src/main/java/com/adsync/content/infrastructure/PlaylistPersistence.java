package com.adsync.content.infrastructure;

import com.adsync.content.application.Playlists;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import com.adsync.content.domain.Playlist.Item;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class PlaylistPersistence implements Playlists {
  private final JpaPlaylists playlists;
  private final JpaPlaylistItems playlistItems;

  @Override
  public void create(Playlist playlist) {
    playlists.save(new PlaylistEntity(playlist));
  }

  @Override
  public boolean existsById(UUID id) {
    return playlists.existsById(id);
  }

  @Override
  public Page<Playlist> findAll(Pageable page) {
    return playlists.findAll(page).map(PlaylistEntity::toDomain);
  }

  @Override
  public Optional<Detail> findDetail(UUID id) {
    List<JpaPlaylists.DetailRow> rows = playlists.findDetailRows(id);
    return rows.stream()
        .findFirst()
        .map(
            first -> {
              var items =
                  rows.stream()
                      .filter(row -> row.getItem() != null)
                      .map(row -> row.getItem().toDomain(row.getOriginalName(), row.getMediaType()))
                      .toList();
              return new Detail(first.getPlaylist().toDomain(), items);
            });
  }

  @Override
  public Optional<Detail> findDetailForUpdate(UUID id) {
    // Khóa bản ghi playlist trước khi đọc các mục để các lần chỉnh sửa nối tiếp nhau.
    return playlists.lockById(id).flatMap(playlist -> findDetail(id));
  }

  @Override
  public void updateItems(Detail detail) {
    UUID playlistId = detail.playlist().id();
    PlaylistEntity playlist = playlists.getReferenceById(playlistId);
    var removed =
        playlistItems.findAllByPlaylist_Id(playlistId).stream()
            .collect(Collectors.toMap(PlaylistItemEntity::getId, Function.identity()));
    for (Item item : detail.items()) {
      var existing = removed.remove(item.id());
      if (existing == null) {
        playlistItems.save(new PlaylistItemEntity(playlist, item));
      } else {
        existing.setPosition(item.position());
      }
    }
    if (!removed.isEmpty()) {
      playlistItems.deleteAll(removed.values());
    }
    playlist.setUpdatedAt(detail.playlist().updatedAt());
  }
}
