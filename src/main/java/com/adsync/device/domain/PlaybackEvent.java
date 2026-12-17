package com.adsync.device.domain;

import java.time.Instant;
import java.util.UUID;

public record PlaybackEvent(
    UUID eventId,
    UUID mediaId,
    UUID campaignId,
    UUID scheduleEntryId,
    Instant startedAt,
    Instant endedAt,
    String result,
    int assignmentVersion) {

  public PlaybackEvent withReferences(UUID mediaId, UUID campaignId, UUID scheduleEntryId) {
    return new PlaybackEvent(
        eventId,
        mediaId,
        campaignId,
        scheduleEntryId,
        startedAt,
        endedAt,
        result,
        assignmentVersion);
  }

  public record Log(UUID id, UUID deviceId, PlaybackEvent event, Instant receivedAt) {}

  public record Filter(UUID deviceId, Instant from, Instant to) {}

  public record ScheduleReference(UUID entryId, UUID campaignId, UUID mediaId) {
    public boolean matches(PlaybackEvent event) {
      return (event.mediaId() == null || mediaId.equals(event.mediaId()))
          && (event.campaignId() == null || campaignId.equals(event.campaignId()));
    }
  }
}
