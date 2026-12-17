package com.adsync.ai.application;

import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.DeviceStatus;
import com.adsync.device.application.DeviceOperationsService.PlaybackActivity;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAck;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record OperationsSummary(UUID id, Window window, Report report) {
  public record Window(Instant from, Instant to) {}

  public enum Step {
    DEVICES,
    ACKNOWLEDGEMENTS,
    PLAYBACK,
    SUMMARY
  }

  public record Facts(
      DeviceCounts devices, ScheduleAckCounts acknowledgements, PlaybackCounts playback) {}

  public record Details(
      List<DeviceStatus> devices,
      List<ScheduleAck> acknowledgements,
      List<PlaybackActivity> playback) {}

  public record Report(Facts facts, Map<Step, String> explanations, String note, Details details) {
    public Report {
      explanations = Map.copyOf(explanations);
    }
  }

  public record HistoryEntry(UUID id, Window window) {}

  public record HistoryPage(List<HistoryEntry> items, boolean hasNext) {}
}
