package com.adsync.device.application;

import com.adsync.identity.application.CurrentUser;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DeviceOperationsService {
  private final DeviceOperationsMetrics metrics;
  private final DeviceTelemetry telemetry;

  public DeviceCounts summarizeStatus(CurrentUser user, Instant now) {
    return metrics.countDevices(operatorId(user), telemetry.onlineAfter(now));
  }

  public ScheduleAckCounts summarizeScheduleAcks(CurrentUser user, Instant from, Instant to) {
    return metrics.countScheduleAcks(operatorId(user), from, to);
  }

  public PlaybackCounts summarizePlayback(CurrentUser user, Instant from, Instant to) {
    return metrics.countPlayback(operatorId(user), from, to);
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
}
