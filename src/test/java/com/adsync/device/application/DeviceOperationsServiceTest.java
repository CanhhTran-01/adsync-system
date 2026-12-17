package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeviceOperationsServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-17T01:00:00Z");
  private static final Instant FROM = NOW.minus(Duration.ofDays(1));
  private final DeviceOperationsMetrics metrics = mock(DeviceOperationsMetrics.class);
  private final DeviceOperationsService reports =
      new DeviceOperationsService(
          metrics, new DeviceTelemetry(mock(Devices.class), Duration.ofSeconds(75)));

  @Test
  void usesOneAccountAndTheConfiguredHeartbeatCutoffForUser() {
    var user = new CurrentUser(UUID.randomUUID(), "user@example.test", "User", Role.USER);
    var counts = new DeviceCounts(3, 1, 2);
    when(metrics.countDevices(user.id(), NOW.minusSeconds(75))).thenReturn(counts);

    assertThat(reports.summarizeStatus(user, NOW).counts()).isEqualTo(counts);
    reports.summarizeScheduleAcks(user, FROM, NOW);
    reports.summarizePlayback(user, FROM, NOW);

    verify(metrics).countScheduleAcks(user.id(), FROM, NOW);
    verify(metrics).countPlayback(user.id(), FROM, NOW);
  }

  @Test
  void queriesSystemWideForAdmin() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    reports.summarizeStatus(admin, NOW);
    reports.summarizeScheduleAcks(admin, FROM, NOW);
    reports.summarizePlayback(admin, FROM, NOW);

    verify(metrics).countDevices(null, NOW.minusSeconds(75));
    verify(metrics).countScheduleAcks(null, FROM, NOW);
    verify(metrics).countPlayback(null, FROM, NOW);
  }
}
