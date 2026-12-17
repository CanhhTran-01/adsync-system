package com.adsync.device.application;

import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.time.Instant;
import java.util.UUID;

public interface DeviceOperationsMetrics {
  DeviceCounts countDevices(UUID operatorId, Instant onlineAfter);

  ScheduleAckCounts countScheduleAcks(UUID operatorId, Instant from, Instant to);

  PlaybackCounts countPlayback(UUID operatorId, Instant from, Instant to);
}
