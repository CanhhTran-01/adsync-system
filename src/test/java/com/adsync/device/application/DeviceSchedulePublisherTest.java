package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.CommandType;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.device.domain.Device.PublishSchedule.Entry;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeviceSchedulePublisherTest {
  private final DeviceService devices = mock(DeviceService.class);
  private final DeviceCommands commands = mock(DeviceCommands.class);
  private final MediaDownloads media = mock(MediaDownloads.class);
  private final DeviceSchedulePublisher publisher =
      new DeviceSchedulePublisher(devices, commands, media);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "owner@example.test", "Owner", Role.USER);
  private final UUID deviceId = UUID.randomUUID();
  private final UUID mediaId = UUID.randomUUID();

  @Test
  void queuesTheScheduleForTheAssignedDeviceAndChecksRepeatedMediaOnce() {
    var schedule = schedule();
    var device = mock(Device.class);
    when(device.assignmentVersion()).thenReturn(2);
    when(devices.requireAssignmentForUpdate(user, deviceId)).thenReturn(device);

    var command = publisher.enqueue(user, deviceId, schedule);

    assertThat(command.type()).isEqualTo(CommandType.PUBLISH_SCHEDULE);
    assertThat(command.deviceId()).isEqualTo(deviceId);
    assertThat(command.payload()).isEqualTo(schedule);
    assertThat(command.status()).isEqualTo(CommandStatus.PENDING);
    assertThat(command.assignmentVersion()).isEqualTo(2);
    assertThat(command.expiresAt()).isEqualTo(command.createdAt().plusSeconds(120));
    var calls = inOrder(devices, media, commands);
    calls.verify(devices).requireAssignmentForUpdate(user, deviceId);
    calls.verify(media).requireReady(mediaId);
    calls.verify(commands).create(command);
  }

  @Test
  void doesNotQueueForAnInaccessibleDevice() {
    var failure = new AppException(ErrorCode.DEVICE_NOT_FOUND);
    doThrow(failure).when(devices).requireAssignmentForUpdate(user, deviceId);

    assertThatThrownBy(() -> publisher.enqueue(user, deviceId, schedule())).isSameAs(failure);
    verifyNoInteractions(media, commands);
  }

  @Test
  void doesNotQueueWhenAMediaAssetIsNotReady() {
    var failure = new AppException(ErrorCode.MEDIA_NOT_READY);
    doThrow(failure).when(media).requireReady(mediaId);

    assertThatThrownBy(() -> publisher.enqueue(user, deviceId, schedule())).isSameAs(failure);
    verifyNoInteractions(commands);
  }

  private PublishSchedule schedule() {
    var start = Instant.parse("2026-12-20T10:00:00Z");
    UUID campaign = UUID.randomUUID();
    return new PublishSchedule(
        UUID.randomUUID(),
        List.of(
            new Entry(UUID.randomUUID(), mediaId, campaign, start, start.plusSeconds(10)),
            new Entry(
                UUID.randomUUID(),
                mediaId,
                campaign,
                start.plusSeconds(10),
                start.plusSeconds(20))));
  }
}
