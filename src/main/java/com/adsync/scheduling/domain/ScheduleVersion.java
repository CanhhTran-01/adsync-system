package com.adsync.scheduling.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ScheduleVersion(
    UUID id,
    int versionNumber,
    Status status,
    String solverScore,
    UUID createdBy,
    Instant createdAt) {
  public enum Status {
    DRAFT
  }

  public enum EntryStatus {
    PLANNED
  }

  public record Entry(
      UUID id,
      UUID deviceId,
      UUID campaignId,
      UUID playlistId,
      UUID mediaId,
      Instant startAt,
      Instant endAt,
      EntryStatus status) {
    public static Entry planned(SchedulePlan.Entry slot) {
      var playback = slot.playback();
      return new Entry(
          UUID.randomUUID(),
          playback.deviceId(),
          playback.campaignId(),
          playback.playlistId(),
          playback.mediaId(),
          slot.startAt(),
          slot.endAt(),
          EntryStatus.PLANNED);
    }
  }

  public record Draft(ScheduleVersion version, List<Entry> entries) {
    public Draft {
      entries = List.copyOf(entries);
    }
  }
}
