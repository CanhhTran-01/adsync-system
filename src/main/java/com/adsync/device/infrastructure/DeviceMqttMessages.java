package com.adsync.device.infrastructure;

import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.device.application.DeviceCommands;
import com.adsync.device.application.DeviceTelemetry;
import com.adsync.device.domain.Device.Acknowledgement;
import com.adsync.device.domain.Device.CommandType;
import com.adsync.device.domain.Device.Heartbeat;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
class DeviceMqttMessages {
  static final String TOPIC_PREFIX = "adsync/devices/";
  private static final int MAX_PAYLOAD_BYTES = 8192;
  private final ObjectMapper json;
  private final DeviceTelemetry telemetry;
  private final DeviceCommands commands;

  void receive(String topic, MqttMessage message, Instant now) {
    if (message.isRetained() || message.getPayload().length > MAX_PAYLOAD_BYTES) {
      return;
    }
    String[] parts = topic.split("/", -1);
    if (!topic.startsWith(TOPIC_PREFIX) || parts.length != 4) {
      return;
    }
    try {
      UUID deviceId = UUID.fromString(parts[2]);
      if (!deviceId.toString().equals(parts[2])) {
        return;
      }
      // ACL của broker ghép tài khoản MQTT với ID trên topic. Payload phải trùng ID đó.
      switch (parts[3]) {
        case "heartbeat" -> heartbeat(deviceId, message.getPayload(), now);
        case "acknowledgements" -> acknowledge(deviceId, message.getPayload(), now);
        default -> {}
      }
    } catch (IllegalArgumentException | JacksonException ignored) {
      // Bỏ payload không hợp lệ để MQTT không gửi lại mãi.
    }
  }

  private void heartbeat(UUID deviceId, byte[] payload, Instant now) {
    Heartbeat heartbeat = json.readValue(payload, Heartbeat.class);
    if (heartbeat != null && deviceId.equals(heartbeat.deviceId())) {
      telemetry.record(heartbeat, now);
    }
  }

  private void acknowledge(UUID deviceId, byte[] payload, Instant now) {
    Acknowledgement ack = json.readValue(payload, Acknowledgement.class);
    if (ack != null
        && deviceId.equals(ack.deviceId())
        && ack.commandId() != null
        && ack.status() != null) {
      commands.acknowledge(ack, now);
    }
  }

  byte[] encode(CommandMessage command) {
    return json.writeValueAsBytes(command);
  }

  record CommandMessage(
      UUID commandId,
      UUID deviceId,
      CommandType type,
      int assignmentVersion,
      @JsonFormat(shape = JsonFormat.Shape.STRING) Instant issuedAt,
      @JsonFormat(shape = JsonFormat.Shape.STRING) Instant expiresAt,
      OutboundPayload payload) {}

  sealed interface OutboundPayload permits PlayPayload, SchedulePayload {}

  record PlayPayload(UUID mediaId, String downloadUrl, String checksumSha256, Type mediaType)
      implements OutboundPayload {}

  record SchedulePayload(UUID scheduleVersionId, List<ScheduledMedia> entries)
      implements OutboundPayload {}

  record ScheduledMedia(
      UUID entryId,
      UUID mediaId,
      UUID campaignId,
      @JsonFormat(shape = JsonFormat.Shape.STRING) Instant startAt,
      @JsonFormat(shape = JsonFormat.Shape.STRING) Instant endAt,
      String downloadUrl,
      String checksumSha256,
      Type mediaType) {}
}
