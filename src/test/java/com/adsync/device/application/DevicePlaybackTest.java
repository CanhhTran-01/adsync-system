package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DevicePlaybackTest {
  private final Devices devices = mock(Devices.class);
  private final DeviceCommands commands = mock(DeviceCommands.class);
  private final DeviceService deviceService = mock(DeviceService.class);
  private final MediaDownloads media = mock(MediaDownloads.class);
  private final DevicePlayback playback =
      new DevicePlayback(
          devices,
          deviceService,
          new DeviceTelemetry(devices, Duration.ofSeconds(45)),
          commands,
          media);
  private final CurrentUser operator =
      new CurrentUser(UUID.randomUUID(), "agency@example.test", "Agency", Role.USER);
  private final UUID deviceId = UUID.randomUUID();
  private final UUID mediaId = UUID.randomUUID();

  @Test
  void assignedUserQueuesReadyMedia() {
    assignedTo(operator.id(), Instant.now());

    var command = playback.play(operator, deviceId, mediaId);

    verify(media).requireOwnedReady(mediaId, operator.id());
    verify(commands).create(command);
    assertThat(command.status()).isEqualTo(CommandStatus.PENDING);
    assertThat(command.payload()).isEqualTo(new Device.Play(mediaId));
    assertThat(command.assignmentVersion()).isEqualTo(2);
  }

  @Test
  void assignedUserCannotQueueMediaOwnedBySomeoneElse() {
    assignedTo(operator.id(), Instant.now());
    doThrow(new AppException(ErrorCode.MEDIA_NOT_FOUND))
        .when(media)
        .requireOwnedReady(mediaId, operator.id());

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_FOUND));
    verifyNoInteractions(commands);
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
    assignedTo(UUID.randomUUID(), Instant.now());

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
    verifyNoInteractions(media, commands);
  }

  @Test
  void unassignedDeviceDoesNotQueueCommands() {
    assignedTo(null, Instant.now());

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
    verifyNoInteractions(media, commands);
  }

  @Test
  void offlineDeviceDoesNotQueueCommands() {
    assignedTo(operator.id(), Instant.now().minusSeconds(60));

    assertThatThrownBy(() -> playback.play(operator, deviceId, mediaId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_OFFLINE));
    verifyNoInteractions(media, commands);
  }

  @Test
  void newOperatorCannotReadAnEarlierAssignmentsCommand() {
    var device = mock(Device.class);
    var earlierCommand = mock(Command.class);
    UUID commandId = UUID.randomUUID();
    when(device.assignmentVersion()).thenReturn(2);
    when(earlierCommand.assignmentVersion()).thenReturn(1);
    when(deviceService.get(operator, deviceId)).thenReturn(device);
    when(commands.find(deviceId, commandId)).thenReturn(Optional.of(earlierCommand));

    assertThatThrownBy(() -> playback.get(operator, deviceId, commandId))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_COMMAND_NOT_FOUND));
  }

  private void assignedTo(UUID operatorId, Instant seenAt) {
    when(devices.findForUpdate(deviceId))
        .thenReturn(
            Optional.of(
                new Device(
                    deviceId,
                    "screen-1",
                    "Screen 1",
                    operatorId,
                    MqttProvisioning.notRequested(),
                    seenAt,
                    null,
                    seenAt,
                    2)));
  }
}
