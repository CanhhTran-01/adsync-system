package com.adsync.device.application;

import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.DeviceStatus;
import com.adsync.device.application.DeviceOperationsService.PlaybackActivity;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAck;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface DeviceOperationsMetrics {
  DeviceCounts countDevices(UUID operatorId, Instant onlineAfter);

  ScheduleAckCounts countScheduleAcks(UUID operatorId, Instant from, Instant to);

  PlaybackCounts countPlayback(UUID operatorId, Instant from, Instant to);

  List<DeviceStatus> findDevices(UUID operatorId, Instant onlineAfter, int limit);

  List<ScheduleAck> findScheduleAcks(UUID operatorId, Instant from, Instant to, int limit);

  List<PlaybackActivity> findPlayback(UUID operatorId, Instant from, Instant to, int limit);
}
