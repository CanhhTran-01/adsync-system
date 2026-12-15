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

  public record Playback(
      UUID campaignId,
      UUID playlistId,
      UUID playlistItemId,
      UUID mediaId,
      UUID deviceId,
      Window campaignWindow,
      int durationSeconds) {
    public Playback {
      if (durationSeconds <= 0) {
        throw new IllegalArgumentException("Playback duration must be positive");
      }
    }
  }

  public record Entry(Playback playback, Instant startAt, Instant endAt) {}
}
