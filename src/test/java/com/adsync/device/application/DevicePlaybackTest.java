package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DevicePlaybackTest {
  private final Devices devices = mock(Devices.class);
  private final DeviceCommands commands = mock(DeviceCommands.class);
  private final MediaDownloads media = mock(MediaDownloads.class);
  private final DevicePlayback playback =
      new DevicePlayback(
          devices,
          mock(DeviceService.class),
          new DeviceTelemetry(devices, Duration.ofSeconds(45)),
          commands,
          media);
  private final CurrentUser operator =
      new CurrentUser(UUID.randomUUID(), "agency@example.test", "Agency", Role.USER);
  private final UUID deviceId = UUID.randomUUID();
  private final UUID mediaId = UUID.randomUUID();

  @Test
  void assignedUserQueuesReadyMedia() {
    registeredTo(operator.id(), ApprovalStatus.APPROVED, Instant.now());

    var command = playback.play(operator, deviceId, mediaId);

    verify(media).requireReady(mediaId);
    verify(commands).create(command);
    assertThat(command.status()).isEqualTo(CommandStatus.PENDING);
    assertThat(command.payload().mediaId()).isEqualTo(mediaId);
  }

  @Test
  void administratorCannotSendPlay() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> playback.play(admin, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices, media, commands);
  }

  @Test
  void otherUserCannotControlTheDevice() {
    registeredTo(UUID.randomUUID(), ApprovalStatus.APPROVED, Instant.now());

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
    verifyNoInteractions(media, commands);
  }

  @ParameterizedTest
  @EnumSource(
      value = ApprovalStatus.class,
      names = {"PENDING", "REJECTED"})
  void unapprovedDeviceDoesNotQueueCommands(ApprovalStatus approvalStatus) {
    registeredTo(operator.id(), approvalStatus, Instant.now());

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_APPROVED));
    verifyNoInteractions(media, commands);
  }

  @Test
  void offlineDeviceDoesNotQueueCommands() {
    registeredTo(operator.id(), ApprovalStatus.APPROVED, Instant.now().minusSeconds(60));

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_OFFLINE));
    verifyNoInteractions(media, commands);
  }

  private void registeredTo(UUID operatorId, ApprovalStatus approvalStatus, Instant seenAt) {
    when(devices.findForUpdate(deviceId))
        .thenReturn(
            Optional.of(
                new Device(
                    deviceId,
                    "screen-1",
                    "Screen 1",
                    operatorId,
                    approvalStatus,
                    MqttProvisioning.notRequested(),
                    seenAt,
                    null,
                    seenAt)));
  }
}
