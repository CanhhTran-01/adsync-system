package com.adsync.content.infrastructure;

import com.adsync.content.domain.Playlist;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "playlists")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class PlaylistEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private String name;

  @Column(columnDefinition = "text")
  private String description;

  @Column(nullable = false)
  private UUID createdBy;

  @Column(nullable = false)
  private Instant createdAt;

  @Setter(AccessLevel.PACKAGE)
  @Column(nullable = false)
  private Instant updatedAt;

  PlaylistEntity(Playlist playlist) {
    id = playlist.id();
    name = playlist.name();
    description = playlist.description();
    createdBy = playlist.createdBy();
    createdAt = playlist.createdAt();
    updatedAt = playlist.updatedAt();
  }

  void updateMetadata(Playlist playlist) {
    name = playlist.name();
    description = playlist.description();
    updatedAt = playlist.updatedAt();
  }

  Playlist toDomain() {
    return new Playlist(id, name, description, createdBy, createdAt, updatedAt);
  }
}
