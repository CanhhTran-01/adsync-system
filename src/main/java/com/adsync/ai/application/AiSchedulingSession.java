package com.adsync.ai.application;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.scheduling.application.ScheduleDraftService.Result;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AiSchedulingSession(UUID id, Window window, Report report) {
  public record Window(Instant from, Instant to) {}

  public record Analysis(
      String request, Preview preview, String campaignCommentary, String windowCommentary) {}

  public record Report(Analysis analysis, Draft draft, String draftCommentary) {}

  public record Confirmation(List<UUID> campaignIds, Instant startAt, Instant endAt) {
    public Confirmation {
      campaignIds = List.copyOf(campaignIds);
    }
  }

  public record Draft(
      UUID scheduleVersionId,
      int versionNumber,
      int scheduledEntries,
      String solverScore,
      List<Unassigned> unassigned,
      Confirmation confirmation) {
    static Draft from(Result result, Confirmation confirmation) {
      var version = result.draft().version();
      return new Draft(
          version.id(),
          version.versionNumber(),
          result.draft().entries().size(),
          version.solverScore(),
          result.unassigned().stream().map(Unassigned::from).toList(),
          confirmation);
    }

    public record Unassigned(
        UUID deviceId,
        UUID campaignId,
        UUID playlistId,
        UUID playlistItemId,
        UUID mediaId,
        int durationSeconds) {
      private static Unassigned from(Playback playback) {
        return new Unassigned(
            playback.deviceId(),
            playback.campaignId(),
            playback.playlistId(),
            playback.playlistItemId(),
            playback.mediaId(),
            playback.durationSeconds());
      }
    }
  }

  public record Entry(UUID id, Window window) {}

  public record HistoryPage(List<Entry> items, boolean hasNext) {}
}
