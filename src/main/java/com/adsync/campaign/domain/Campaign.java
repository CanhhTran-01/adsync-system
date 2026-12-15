package com.adsync.campaign.domain;

import java.time.Instant;
import java.util.UUID;

public record Campaign(
    UUID id,
    UUID ownerUserId,
    Details details,
    Status status,
    Instant createdAt,
    Instant updatedAt) {

  public record Details(
      UUID playlistId,
      String name,
      String description,
      Instant startAt,
      Instant endAt,
      int priority,
      Long targetPlayCount) {}

  public enum Status {
    DRAFT
  }
}
