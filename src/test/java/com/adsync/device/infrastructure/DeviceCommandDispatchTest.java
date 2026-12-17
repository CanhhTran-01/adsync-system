package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.content.application.MediaDownloads.Download;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.device.application.DeviceCommands;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.CommandType;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.device.domain.Device.PublishSchedule.Entry;
import com.adsync.device.infrastructure.DeviceMqttMessages.CommandMessage;
import com.adsync.device.infrastructure.DeviceMqttMessages.SchedulePayload;
import com.adsync.device.infrastructure.DeviceMqttMessages.ScheduledMedia;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DeviceCommandDispatchTest {
  private final DeviceCommands commands = mock(DeviceCommands.class);
  private final MediaDownloads media = mock(MediaDownloads.class);
  private final DeviceMqttTransport mqtt = mock(DeviceMqttTransport.class);
  private final DeviceCommandDispatch dispatch = new DeviceCommandDispatch(commands, media, mqtt);
  private final UUID commandId = UUID.randomUUID();
  private final UUID deviceId = UUID.randomUUID();
  private final UUID mediaId = UUID.randomUUID();
  private final Instant now = Instant.now();
  private final PublishSchedule schedule = schedule();

  @Test
  void retriesWithTheSameCommandIdAndFreshDownloadUrls() throws Exception {
    var first = command(1);
    var retry = command(2);
    when(mqtt.connect()).thenReturn(true);
    when(commands.claimNext(any()))
        .thenReturn(Optional.of(first))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(retry))
        .thenReturn(Optional.empty());
    when(media.sign(mediaId, Duration.ofMinutes(5)))
        .thenReturn(
            new Download("http://minio/first", "sha256", Type.VIDEO),
            new Download("http://minio/retry", "sha256", Type.VIDEO));

    dispatch.dispatch();
    dispatch.dispatch();

    var sent = ArgumentCaptor.forClass(CommandMessage.class);
    verify(mqtt, times(2)).publish(sent.capture());
    assertThat(sent.getAllValues())
        .allSatisfy(
            message -> {
              assertThat(message.commandId()).isEqualTo(commandId);
              assertThat(message.deviceId()).isEqualTo(deviceId);
              assertThat(message.type()).isEqualTo(CommandType.PUBLISH_SCHEDULE);
              assertThat(((SchedulePayload) message.payload()).scheduleVersionId())
                  .isEqualTo(schedule.scheduleVersionId());
            });
    assertThat(((SchedulePayload) sent.getAllValues().get(0).payload()).entries())
        .extracting(ScheduledMedia::downloadUrl)
        .containsExactly("http://minio/first", "http://minio/first");
    assertThat(((SchedulePayload) sent.getAllValues().get(1).payload()).entries())
        .extracting(ScheduledMedia::downloadUrl)
        .containsExactly("http://minio/retry", "http://minio/retry");
    verify(media, times(2)).sign(mediaId, Duration.ofMinutes(5));
    verify(commands).recordSent(eq(first), any());
    verify(commands).recordSent(eq(retry), any());
  }

  @Test
  void recordsAnOversizedScheduleAsFailedBeforeItCanBeMarkedSent() throws Exception {
    var command = command(1);
    when(mqtt.connect()).thenReturn(true);
    when(commands.claimNext(any())).thenReturn(Optional.of(command)).thenReturn(Optional.empty());
    when(media.sign(mediaId, Duration.ofMinutes(5)))
        .thenReturn(new Download("http://minio/video", "sha256", Type.VIDEO));
    doThrow(new AppException(ErrorCode.COMMAND_PAYLOAD_TOO_LARGE)).when(mqtt).publish(any());

    dispatch.dispatch();

    verify(commands).recordFailure(eq(command), eq("COMMAND_PAYLOAD_TOO_LARGE"), any());
    verify(commands, never()).recordSent(any(), any());
  }

  private Command command(int attempt) {
    return new Command(
        commandId,
        deviceId,
        schedule,
        CommandStatus.PENDING,
        attempt,
        now.plusSeconds(120),
        null,
        null,
        now,
        null,
        1);
  }

  private PublishSchedule schedule() {
    UUID campaignId = UUID.randomUUID();
    return new PublishSchedule(
        UUID.randomUUID(),
        List.of(
            new Entry(UUID.randomUUID(), mediaId, campaignId, now, now.plusSeconds(30)),
            new Entry(
                UUID.randomUUID(), mediaId, campaignId, now.plusSeconds(30), now.plusSeconds(60))));
  }
}
