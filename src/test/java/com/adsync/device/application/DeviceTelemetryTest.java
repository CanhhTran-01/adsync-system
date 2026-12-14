package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.Heartbeat;
import com.adsync.device.domain.Device.MqttProvisioning;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DeviceTelemetryTest {
  private final Devices devices = mock(Devices.class);
  private final DeviceTelemetry telemetry = new DeviceTelemetry(devices, Duration.ofSeconds(45));
  private final Instant now = Instant.parse("2026-12-14T04:00:00Z");
  private final UUID id = UUID.randomUUID();

  @Test
  void onlineStatusUsesServerReceiptAndExpiresAtTheBoundary() {
    var heartbeat = new Heartbeat(id, now.minusSeconds(2), "1.0");
    telemetry.record(heartbeat, now);
    verify(devices).recordHeartbeat(heartbeat, now);

    var device =
        new Device(
            id,
            "screen",
            "Screen",
            null,
            ApprovalStatus.APPROVED,
            MqttProvisioning.notRequested(),
            now,
            "1.0",
            now);
    assertThat(telemetry.status(device, now.plusSeconds(44))).isEqualTo(Device.Status.ONLINE);
    assertThat(telemetry.status(device, now.plusSeconds(45))).isEqualTo(Device.Status.OFFLINE);
  }

  @ParameterizedTest
  @EnumSource(
      value = ApprovalStatus.class,
      names = {"PENDING", "REJECTED"})
  void unapprovedDeviceIsOfflineEvenWithRecentHeartbeat(ApprovalStatus approvalStatus) {
    var device =
        new Device(
            id,
            "screen",
            "Screen",
            null,
            approvalStatus,
            MqttProvisioning.notRequested(),
            now,
            "1.0",
            now);

    assertThat(telemetry.status(device, now)).isEqualTo(Device.Status.OFFLINE);
  }

  @Test
  void ignoresStaleAndFutureHeartbeats() {
    telemetry.record(new Heartbeat(id, now.minusSeconds(45), null), now);
    telemetry.record(new Heartbeat(id, now.plusSeconds(31), null), now);

    verifyNoInteractions(devices);
  }
}
