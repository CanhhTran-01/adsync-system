package com.adsync.content.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import com.adsync.content.domain.Playlist.Item;
import com.adsync.content.domain.Playlist.MetadataChanges;
import com.adsync.content.domain.Playlist.PlaybackItem;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlaylistService {
  private final Playlists playlists;
  private final MediaAssets mediaAssets;

  @Transactional
  public Playlist create(String name, String description, UUID createdBy) {
    Instant now = Instant.now();
    var playlist = new Playlist(UUID.randomUUID(), name.strip(), description, createdBy, now, now);
    playlists.create(playlist);
    return playlist;
  }

  @Transactional
  public Playlist updateMetadata(UUID id, MetadataChanges changes, UUID ownerId) {
    Playlist current =
        playlists
            .findOwnedForUpdate(id, ownerId)
            .orElseThrow(() -> new AppException(ErrorCode.PLAYLIST_NOT_FOUND));
    // Áp dụng các trường được gửi sau khi khóa playlist để giữ các cập nhật đồng thời.
    String name = changes.name() == null ? current.name() : changes.name().strip();
    String description =
        changes.descriptionProvided() ? changes.description() : current.description();
    if (name.isBlank() || name.length() > 255) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    if (current.name().equals(name) && Objects.equals(current.description(), description)) {
      return current;
    }
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    var updated =
        new Playlist(id, name, description, current.createdBy(), current.createdAt(), now);
    playlists.updateMetadata(updated);
    return updated;
  }

  @Transactional
  public void delete(UUID id, UUID ownerId) {
    if (!playlists.deleteOwned(id, ownerId)) {
      throw new AppException(ErrorCode.PLAYLIST_NOT_FOUND);
    }
  }

  public Page<Playlist> list(UUID ownerId, Pageable page) {
    return playlists.findAllByCreatedBy(ownerId, page);
  }

  public void requireOwned(UUID id, UUID ownerId) {
    playlists
        .findById(id)
        .filter(playlist -> ownerId.equals(playlist.createdBy()))
        .orElseThrow(() -> new AppException(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  public Detail getOwned(UUID id, UUID ownerId) {
    return playlists
        .findDetail(id)
        .filter(detail -> ownerId.equals(detail.playlist().createdBy()))
        .orElseThrow(() -> new AppException(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  public String getName(UUID id) {
    return playlists
        .findById(id)
        .map(Playlist::name)
        .orElseThrow(() -> new AppException(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  public List<PlaybackItem> getReadyItems(UUID id) {
    // Bên gọi kiểm tra quyền với chiến dịch trước khi đọc playlist đã liên kết.
    List<Item> items =
        playlists
            .findDetail(id)
            .orElseThrow(() -> new AppException(ErrorCode.PLAYLIST_NOT_FOUND))
            .items();
    if (items.isEmpty()) {
      return List.of();
    }

    List<UUID> mediaIds = items.stream().map(Item::mediaId).distinct().toList();
    var assetsById =
        mediaAssets.findAllById(mediaIds).stream()
            .collect(Collectors.toMap(MediaAsset::id, Function.identity()));

    // Đọc media theo lô nhưng giữ thứ tự playlist và từng lần lặp của cùng một media.
    return items.stream()
        .map(
            item -> {
              MediaAsset asset = assetsById.get(item.mediaId());
              if (asset == null) {
                throw new AppException(ErrorCode.MEDIA_NOT_FOUND);
              }
              requireReady(asset);
              return new PlaybackItem(item, asset.metadata().durationSeconds());
            })
        .toList();
  }

  @Transactional
  public Item append(UUID id, UUID mediaId, UUID ownerId) {
    Detail detail = requireForUpdate(id, ownerId);
    var media =
        mediaAssets
            .findByIdAndCreatedBy(mediaId, ownerId)
            .orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
    requireReady(media);

    Instant now = Instant.now();
    var item = Item.fromMedia(UUID.randomUUID(), media, detail.items().size() + 1, now);
    var orderedItems = new ArrayList<>(detail.items());
    orderedItems.add(item);
    playlists.updateItems(detail.withItems(orderedItems, now));
    return item;
  }

  @Transactional
  public Detail reorder(UUID id, List<UUID> itemIds, UUID ownerId) {
    Detail detail = requireForUpdate(id, ownerId);
    var byId = detail.items().stream().collect(Collectors.toMap(Item::id, Function.identity()));
    // Gửi đủ ID mục hiện tại để một yêu cầu cũ không làm mất mục vừa được thêm.
    if (itemIds.size() != byId.size() || !byId.keySet().equals(new HashSet<>(itemIds))) {
      throw new AppException(ErrorCode.INVALID_PLAYLIST_ORDER);
    }

    List<Item> orderedItems = itemIds.stream().map(byId::get).toList();
    if (detail.items().equals(orderedItems)) {
      return detail;
    }
    return saveOrder(detail, orderedItems);
  }

  @Transactional
  public void remove(UUID id, UUID itemId, UUID ownerId) {
    Detail detail = requireForUpdate(id, ownerId);
    List<Item> remaining =
        detail.items().stream().filter(item -> !item.id().equals(itemId)).toList();
    if (remaining.size() == detail.items().size()) {
      throw new AppException(ErrorCode.PLAYLIST_ITEM_NOT_FOUND);
    }
    saveOrder(detail, remaining);
  }

  private Detail requireForUpdate(UUID id, UUID ownerId) {
    return playlists
        .findOwnedDetailForUpdate(id, ownerId)
        .orElseThrow(() -> new AppException(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  private static void requireReady(MediaAsset asset) {
    if (asset.processingStatus() != Status.READY) {
      throw new AppException(ErrorCode.MEDIA_NOT_READY);
    }
  }

  private Detail saveOrder(Detail detail, List<Item> orderedItems) {
    Detail updated = detail.withItems(orderedItems, Instant.now());
    playlists.updateItems(updated);
    return updated;
  }
}
