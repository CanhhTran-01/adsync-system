package com.adsync.content.domain;

import java.time.Instant;
import java.util.UUID;

public record MediaAsset(
    UUID id,
    String originalName,
    MediaFormat format,
    long fileSize,
    String checksum,
    String storageKey,
    String thumbnailKey,
    Status processingStatus,
    Metadata metadata,
    UUID createdBy,
    Instant createdAt,
    Instant updatedAt) {

  public MediaAsset processing() {
    return transition(Status.PROCESSING, metadata, null);
  }

  public MediaAsset ready(Metadata metadata, String thumbnailKey) {
    return transition(Status.READY, metadata, thumbnailKey);
  }

  public MediaAsset failed() {
    return transition(Status.FAILED, new Metadata(null, null, null), null);
  }

  private MediaAsset transition(Status status, Metadata metadata, String thumbnailKey) {
    return new MediaAsset(
        id,
        originalName,
        format,
        fileSize,
        checksum,
        storageKey,
        thumbnailKey,
        status,
        metadata,
        createdBy,
        createdAt,
        Instant.now());
  }

  public enum Status {
    UPLOADING,
    PROCESSING,
    READY,
    FAILED
  }

  public record Metadata(Integer durationSeconds, Integer width, Integer height) {}
}
