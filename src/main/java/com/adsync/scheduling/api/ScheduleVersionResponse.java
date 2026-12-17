package com.adsync.scheduling.api;

import com.adsync.scheduling.application.ScheduleDraftService.Result;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.EntryStatus;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record ScheduleVersionResponse(
    UUID scheduleVersionId,
    int versionNumber,
    Status status,
    String solverScore,
    UUID createdBy,
    Instant createdAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) Instant approvedAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) Instant publishedAt,
    List<ScheduledEntry> entries,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<UnassignedPlayback> unassigned) {
  static ScheduleVersionResponse from(Result result) {
    return from(
        result.draft(), result.unassigned().stream().map(UnassignedPlayback::from).toList());
  }

  static ScheduleVersionResponse from(Detail detail) {
    return from(detail, null);
  }

  private static ScheduleVersionResponse from(Detail detail, List<UnassignedPlayback> unassigned) {
    var version = detail.version();
    var concurrent = detail.entriesOverlappingOtherDevices();
    return new ScheduleVersionResponse(
        version.id(),
        version.versionNumber(),
        version.status(),
        version.solverScore(),
        version.createdBy(),
        version.createdAt(),
        version.approvedAt(),
        version.publishedAt(),
        detail.entries().stream()
            .map(entry -> ScheduledEntry.from(entry, concurrent.contains(entry.id())))
            .toList(),
        unassigned);
  }

  record ScheduledEntry(
      UUID scheduleEntryId,
      UUID deviceId,
      UUID campaignId,
      UUID playlistId,
      UUID mediaId,
      Instant startAt,
      Instant endAt,
      EntryStatus status,
      boolean overlapsOtherDevice) {
    private static ScheduledEntry from(Entry entry, boolean overlapsOtherDevice) {
      return new ScheduledEntry(
          entry.id(),
          entry.deviceId(),
          entry.campaignId(),
          entry.playlistId(),
          entry.mediaId(),
          entry.startAt(),
          entry.endAt(),
          entry.status(),
          overlapsOtherDevice);
    }
  }

  record UnassignedPlayback(
      UUID deviceId,
      UUID campaignId,
      UUID playlistId,
      UUID playlistItemId,
      UUID mediaId,
      int durationSeconds) {
    private static UnassignedPlayback from(Playback playback) {
      return new UnassignedPlayback(
          playback.deviceId(),
          playback.campaignId(),
          playback.playlistId(),
          playback.playlistItemId(),
          playback.mediaId(),
          playback.durationSeconds());
    }
  }
}
