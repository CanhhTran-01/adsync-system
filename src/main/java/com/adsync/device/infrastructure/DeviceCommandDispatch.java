package com.adsync.device.infrastructure;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.content.application.MediaDownloads.Download;
import com.adsync.device.application.DeviceCommands;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.Play;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.device.infrastructure.DeviceMqttMessages.CommandMessage;
import com.adsync.device.infrastructure.DeviceMqttMessages.PlayPayload;
import com.adsync.device.infrastructure.DeviceMqttMessages.SchedulePayload;
import com.adsync.device.infrastructure.DeviceMqttMessages.ScheduledMedia;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@RequiredArgsConstructor
class DeviceCommandDispatch {
  private final DeviceCommands commands;
  private final MediaDownloads media;
  private final DeviceMqttTransport mqtt;

  @Scheduled(fixedDelay = 1_000)
  void dispatch() {
    commands.expireOrFail(Instant.now());
    if (!mqtt.connect()) {
      return;
    }
    for (int sent = 0; sent < 10; sent++) {
      var command = commands.claimNext(Instant.now());
      if (command.isEmpty()) {
        break;
      }
      publish(command.orElseThrow());
    }
  }

  private void publish(Command command) {
    // Tạo URL ngay khi gửi để mỗi lần thử lại có URL còn hạn.
    try {
      var payload =
          switch (command.payload()) {
            case Play play -> playPayload(play);
            case PublishSchedule schedule -> schedulePayload(schedule);
          };
      if (!Instant.now().isBefore(command.expiresAt())) {
        return;
      }
      mqtt.publish(
          new CommandMessage(
              command.id(),
              command.deviceId(),
              command.type(),
              command.assignmentVersion(),
              command.createdAt(),
              command.expiresAt(),
              payload));
      commands.recordSent(command, Instant.now());
    } catch (AppException error) {
      if (error.getErrorCode() == ErrorCode.COMMAND_PAYLOAD_TOO_LARGE) {
        commands.recordFailure(command, error.getErrorCode().getCode(), Instant.now());
      }
      log.warn("Không chuẩn bị được lệnh MQTT {}, mã lỗi {}", command.id(), error.getErrorCode());
    } catch (MqttException error) {
      log.warn("Không gửi được lệnh {} qua MQTT, mã lỗi {}", command.id(), error.getReasonCode());
    }
  }

  private PlayPayload playPayload(Play play) {
    var download = sign(play.mediaId());
    return new PlayPayload(
        play.mediaId(), download.url(), download.checksumSha256(), download.mediaType());
  }

  private SchedulePayload schedulePayload(PublishSchedule schedule) {
    var downloads = new HashMap<UUID, Download>();
    var entries =
        schedule.entries().stream()
            .map(
                entry -> {
                  var download = downloads.computeIfAbsent(entry.mediaId(), this::sign);
                  return new ScheduledMedia(
                      entry.entryId(),
                      entry.mediaId(),
                      entry.campaignId(),
                      entry.startAt(),
                      entry.endAt(),
                      download.url(),
                      download.checksumSha256(),
                      download.mediaType());
                })
            .toList();
    return new SchedulePayload(schedule.scheduleVersionId(), entries);
  }

  private Download sign(UUID mediaId) {
    return media.sign(mediaId, Duration.ofMinutes(5));
  }
}
