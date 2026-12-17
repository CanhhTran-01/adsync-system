package com.adsync.device.application;

import com.adsync.identity.application.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class DeviceOperationsService {
  private static final int DETAIL_LIMIT = 20;
  private final DeviceOperationsMetrics metrics;
  private final DeviceTelemetry telemetry;

  public Snapshot<DeviceCounts, DeviceStatus> summarizeStatus(CurrentUser user, Instant now) {
    var operator = operatorId(user);
    var onlineAfter = telemetry.onlineAfter(now);
    return new Snapshot<>(
        metrics.countDevices(operator, onlineAfter),
        metrics.findDevices(operator, onlineAfter, DETAIL_LIMIT));
  }

  public Snapshot<ScheduleAckCounts, ScheduleAck> summarizeScheduleAcks(
      CurrentUser user, Instant from, Instant to) {
    var operator = operatorId(user);
    return new Snapshot<>(
        metrics.countScheduleAcks(operator, from, to),
        metrics.findScheduleAcks(operator, from, to, DETAIL_LIMIT));
  }

  public Snapshot<PlaybackCounts, PlaybackActivity> summarizePlayback(
      CurrentUser user, Instant from, Instant to) {
    var operator = operatorId(user);
    return new Snapshot<>(
        metrics.countPlayback(operator, from, to),
        metrics.findPlayback(operator, from, to, DETAIL_LIMIT));
  }

  private static UUID operatorId(CurrentUser user) {
    // Chỉ ADMIN có thể chạy câu truy vấn trên toàn bộ danh mục thiết bị.
    return switch (user.role()) {
      case ADMIN -> null;
      case USER -> Objects.requireNonNull(user.id());
    };
  }

  public record DeviceCounts(long total, long online, long offline) {}

  public record ScheduleAckCounts(
      long total, long acknowledged, long awaitingAck, long failed, long expired) {}

  public record PlaybackCounts(long recorded, long completed, long reportingDevices) {}

  public record Snapshot<C, T>(C counts, List<T> entries) {}

  public record DeviceStatus(
      UUID id, String name, String code, boolean online, Instant lastSeenAt) {}

  public record ScheduleAck(
      UUID id, String device, String status, Instant createdAt, Instant acknowledgedAt) {}

  public record PlaybackActivity(
      UUID id, String device, Instant startedAt, Instant endedAt, String result) {}
}
