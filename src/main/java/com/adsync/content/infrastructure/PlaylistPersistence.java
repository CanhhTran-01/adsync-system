package com.adsync.content.infrastructure;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.Playlists;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import com.adsync.content.domain.Playlist.Item;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class PlaylistPersistence implements Playlists {
  private static final String FOREIGN_KEY_VIOLATION = "23503";

  private final JpaPlaylists playlists;
  private final JpaPlaylistItems playlistItems;

  @Override
  public void create(Playlist playlist) {
    playlists.save(new PlaylistEntity(playlist));
  }

  @Override
  public Optional<Playlist> findById(UUID id) {
    return playlists.findById(id).map(PlaylistEntity::toDomain);
  }

  @Override
  public Page<Playlist> findAllByCreatedBy(UUID createdBy, Pageable page) {
    return playlists.findAllByCreatedBy(createdBy, page).map(PlaylistEntity::toDomain);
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
                      .filter(row -> row.item() != null)
                      .map(row -> row.item().toDomain(row.originalName(), row.mediaType()))
                      .toList();
              return new Detail(first.playlist().toDomain(), items);
            });
  }

  @Override
  public Optional<Playlist> findOwnedForUpdate(UUID id, UUID createdBy) {
    return playlists.lockOwnedById(id, createdBy).map(PlaylistEntity::toDomain);
  }

  @Override
  public Optional<Detail> findOwnedDetailForUpdate(UUID id, UUID createdBy) {
    // Khóa bản ghi playlist trước khi đọc các mục để các lần chỉnh sửa nối tiếp nhau.
    return playlists.lockOwnedById(id, createdBy).flatMap(playlist -> findDetail(id));
  }

  @Override
  public void updateMetadata(Playlist playlist) {
    playlists.getReferenceById(playlist.id()).updateMetadata(playlist);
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

  @Override
  public boolean deleteOwned(UUID id, UUID createdBy) {
    // PostgreSQL xóa các mục cùng playlist và chặn xóa nếu còn chiến dịch hoặc lượt phát tham
    // chiếu.
    try {
      return playlists.deleteOwned(id, createdBy) == 1;
    } catch (DataIntegrityViolationException error) {
      if (error.getMostSpecificCause() instanceof SQLException sql
          && FOREIGN_KEY_VIOLATION.equals(sql.getSQLState())) {
        throw new AppException(ErrorCode.PLAYLIST_IN_USE, error);
      }
      throw error;
    }
  }
}
