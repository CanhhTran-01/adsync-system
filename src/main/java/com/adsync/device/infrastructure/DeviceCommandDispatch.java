package com.adsync.device.infrastructure;

import com.adsync.common.error.AppException;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.application.DeviceCommands;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.infrastructure.DeviceMqttMessages.PlayMessage;
import com.adsync.device.infrastructure.DeviceMqttMessages.PlayPayload;
import java.time.Duration;
import java.time.Instant;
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
    var mediaId = command.payload().mediaId();
    try {
      var download = media.sign(mediaId, Duration.ofMinutes(5));
      if (!Instant.now().isBefore(command.expiresAt())) {
        return;
      }
      mqtt.publish(
          new PlayMessage(
              command.id(),
              command.deviceId(),
              "PLAY",
              command.createdAt(),
              command.expiresAt(),
              new PlayPayload(
                  mediaId, download.url(), download.checksumSha256(), download.mediaType())));
      commands.recordSent(command, Instant.now());
    } catch (AppException error) {
      log.warn("Không tạo được liên kết tải cho lệnh {}: {}", command.id(), error.getErrorCode());
    } catch (MqttException error) {
      log.warn("Không gửi được lệnh {} qua MQTT, mã lỗi {}", command.id(), error.getReasonCode());
    }
  }
}
