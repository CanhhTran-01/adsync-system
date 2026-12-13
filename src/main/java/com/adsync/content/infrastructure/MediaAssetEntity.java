package com.adsync.content.infrastructure;

import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat;
import com.adsync.content.domain.MediaFormat.Type;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "media_assets")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class MediaAssetEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private String originalName;

  @Column(nullable = false, unique = true)
  private String storageKey;

  private String thumbnailKey;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private Type mediaType;

  @Column(nullable = false, length = 100)
  private String mimeType;

  @Column(nullable = false, length = 10)
  private String fileExtension;

  @Column(nullable = false)
  private long fileSize;

  private Integer durationSeconds;
  private Integer width;
  private Integer height;

  @Column(nullable = false, length = 64)
  private String checksum;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private Status processingStatus;

  @Column(nullable = false)
  private UUID createdBy;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant updatedAt;

  MediaAssetEntity(MediaAsset asset) {
    id = asset.id();
    originalName = asset.originalName();
    storageKey = asset.storageKey();
    thumbnailKey = asset.thumbnailKey();
    mediaType = asset.format().getType();
    mimeType = asset.format().getMimeType();
    fileExtension = asset.format().getExtension();
    fileSize = asset.fileSize();
    durationSeconds = asset.metadata().durationSeconds();
    width = asset.metadata().width();
    height = asset.metadata().height();
    checksum = asset.checksum();
    processingStatus = asset.processingStatus();
    createdBy = asset.createdBy();
    createdAt = asset.createdAt();
    updatedAt = asset.updatedAt();
  }

  MediaAsset toDomain() {
    MediaFormat format = MediaFormat.fromExtension(fileExtension).orElseThrow();
    return new MediaAsset(
        id,
        originalName,
        format,
        fileSize,
        checksum,
        storageKey,
        thumbnailKey,
        processingStatus,
        new Metadata(durationSeconds, width, height),
        createdBy,
        createdAt,
        updatedAt);
  }
}
