package com.adsync.scheduling.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SchedulePlan(String score, List<Entry> entries, List<Playback> unassigned) {

  public SchedulePlan {
    entries = List.copyOf(entries);
    unassigned = List.copyOf(unassigned);
  }

  public record Window(Instant startAt, Instant endAt) {}

  public record PlayTarget(UUID campaignId, long count) {}

  public record Playback(
      PlayTarget target,
      UUID playlistId,
      UUID playlistItemId,
      UUID mediaId,
      UUID deviceId,
      Window campaignWindow,
      int durationSeconds,
      long priorityWeight,
      boolean repeat) {
    public Playback {
      if (durationSeconds <= 0) {
        throw new IllegalArgumentException("Playback duration must be positive");
      }
    }

    public Playback(
        UUID campaignId,
        UUID playlistId,
        UUID playlistItemId,
        UUID mediaId,
        UUID deviceId,
        Window campaignWindow,
        int durationSeconds,
        long priorityWeight) {
      this(
          new PlayTarget(campaignId, 0),
          playlistId,
          playlistItemId,
          mediaId,
          deviceId,
          campaignWindow,
          durationSeconds,
          priorityWeight,
          false);
    }

    public UUID campaignId() {
      return target.campaignId();
    }

    public Playback repeatOn(UUID deviceId) {
      return new Playback(
          target,
          playlistId,
          playlistItemId,
          mediaId,
          deviceId,
          campaignWindow,
          durationSeconds,
          priorityWeight,
          true);
    }
  }

  public record Entry(Playback playback, Instant startAt, Instant endAt) {}
}
