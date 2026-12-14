package com.adsync.device.application;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.Heartbeat;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DeviceTelemetry {
  private final Devices devices;
  private final Duration heartbeatTimeout;

  public DeviceTelemetry(
      Devices devices, @Value("${adsync.device.heartbeat-timeout}") Duration heartbeatTimeout) {
    this.devices = devices;
    this.heartbeatTimeout = heartbeatTimeout;
  }

  public void record(Heartbeat heartbeat, Instant now) {
    // Dùng thời điểm nhận để tính trạng thái, chỉ nhận heartbeat mới trong cửa sổ hợp lệ.
    Instant sentAt = heartbeat.sentAt();
    String version = heartbeat.softwareVersion();
    if (sentAt != null
        && sentAt.isAfter(now.minus(heartbeatTimeout))
        && !sentAt.isAfter(now.plusSeconds(30))
        && (version == null || version.length() <= 64)) {
      devices.recordHeartbeat(heartbeat, now);
    }
  }

  public Device.Status status(Device device, Instant now) {
    Instant lastSeen = device.lastSeenAt();
    return device.approvalStatus() == ApprovalStatus.APPROVED
            && lastSeen != null
            && lastSeen.plus(heartbeatTimeout).isAfter(now)
        ? Device.Status.ONLINE
        : Device.Status.OFFLINE;
  }
}
