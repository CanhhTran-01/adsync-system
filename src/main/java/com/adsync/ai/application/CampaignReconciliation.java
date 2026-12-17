package com.adsync.ai.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CampaignReconciliation(UUID id, Window window, Report report) {
  public record Window(Instant from, Instant to) {}

  public enum Step {
    TARGET,
    PLANNED,
    COMPLETED,
    DIFFERENCES
  }

  public record Target(
      UUID campaignId, String name, String playTarget, Instant startAt, Instant endAt) {}

  public record Planned(
      long planned, long devicesWithPlays, long targetDevicesWithoutFullEvidence) {}

  public record Actual(
      long completed, long completedTowardTarget, String remaining, Instant countedThrough) {}

  public record DeviceDifference(
      UUID deviceId,
      String name,
      long planned,
      long completed,
      long difference,
      Instant scheduleEvidenceFrom) {}

  public record Facts(
      Target target, Planned planned, Actual actual, List<DeviceDifference> devices) {}

  public record Report(Facts facts, Map<Step, String> explanations, String note) {
    public Report {
      explanations = Map.copyOf(explanations);
    }
  }

  public record Entry(UUID id, String campaignName, Window window) {}

  public record HistoryPage(List<Entry> items, boolean hasNext) {}
}
