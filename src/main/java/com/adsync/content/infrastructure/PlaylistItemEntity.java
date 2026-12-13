package com.adsync.content.infrastructure;

import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist.Item;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "playlist_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class PlaylistItemEntity {
  @Getter(AccessLevel.PACKAGE)
  @Id
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "playlist_id", nullable = false, updatable = false)
  private PlaylistEntity playlist;

  @Column(nullable = false, updatable = false)
  private UUID mediaAssetId;

  @Setter(AccessLevel.PACKAGE)
  @Column(nullable = false)
  private int position;

  @Column(nullable = false)
  private Instant createdAt;

  PlaylistItemEntity(PlaylistEntity playlist, Item item) {
    id = item.id();
    this.playlist = playlist;
    mediaAssetId = item.mediaId();
    position = item.position();
    createdAt = item.createdAt();
  }

  Item toDomain(String originalName, Type mediaType) {
    return new Item(id, mediaAssetId, originalName, mediaType, position, createdAt);
  }
}
