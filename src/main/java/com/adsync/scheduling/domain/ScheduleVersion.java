package com.adsync.scheduling.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record ScheduleVersion(
    UUID id,
    int versionNumber,
    Status status,
    String solverScore,
    UUID createdBy,
    Instant createdAt,
    Instant approvedAt,
    Instant publishedAt) {

  public ScheduleVersion approved(Instant approvalTime) {
    return new ScheduleVersion(
        id, versionNumber, Status.APPROVED, solverScore, createdBy, createdAt, approvalTime, null);
  }

  public ScheduleVersion published(Instant publicationTime) {
    return new ScheduleVersion(
        id,
        versionNumber,
        Status.PUBLISHED,
        solverScore,
        createdBy,
        createdAt,
        approvedAt,
        publicationTime);
  }

  public enum Status {
    DRAFT,
    APPROVED,
    PUBLISHED,
    SUPERSEDED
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

  public record Detail(ScheduleVersion version, List<Entry> entries) {
    public Detail {
      entries = List.copyOf(entries);
    }
  }

  public record Publication(ScheduleVersion version, List<Delivery> commands) {
    public Publication {
      commands = commands.stream().sorted(Comparator.comparing(Delivery::deviceId)).toList();
    }

    public record Delivery(UUID deviceId, UUID commandId) {}
  }
}
