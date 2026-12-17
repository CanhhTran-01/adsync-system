package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.device.application.DeviceCommands;
import com.adsync.device.application.DeviceTelemetry;
import com.adsync.device.domain.Device.AckStatus;
import com.adsync.device.domain.Device.Acknowledgement;
import com.adsync.device.domain.Device.CommandType;
import com.adsync.device.domain.Device.Heartbeat;
import com.adsync.device.infrastructure.DeviceMqttMessages.CommandMessage;
import com.adsync.device.infrastructure.DeviceMqttMessages.PlayPayload;
import com.adsync.device.infrastructure.DeviceMqttMessages.SchedulePayload;
import com.adsync.device.infrastructure.DeviceMqttMessages.ScheduledMedia;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DeviceMqttMessagesTest {
  private final DeviceTelemetry telemetry = mock(DeviceTelemetry.class);
  private final DeviceCommands commands = mock(DeviceCommands.class);
  private final DeviceMqttMessages handler =
      new DeviceMqttMessages(new JsonMapper(), telemetry, commands);
  private final UUID deviceId = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-12-14T04:00:00Z");

  @Test
  void encodesVideoWithUtcTimestampsAndDownloadMetadata() {
    UUID mediaId = UUID.randomUUID();
    var payload = new PlayPayload(mediaId, "http://minio/video", "checksum", Type.VIDEO);
    var play =
        new CommandMessage(
            UUID.randomUUID(), deviceId, CommandType.PLAY, 1, now, now.plusSeconds(120), payload);

    var json = new JsonMapper().readTree(handler.encode(play));

    assertThat(json.path("issuedAt").asString()).isEqualTo("2026-12-14T04:00:00Z");
    assertThat(json.path("expiresAt").asString()).isEqualTo("2026-12-14T04:02:00Z");
    assertThat(json.path("assignmentVersion").asInt()).isEqualTo(1);
    assertThat(json.path("payload").path("mediaType").asString()).isEqualTo("VIDEO");
    assertThat(json.path("payload").path("checksumSha256").asString()).isEqualTo("checksum");
    assertThat(json.path("payload").path("downloadUrl").asString()).isEqualTo("http://minio/video");
  }

  @Test
  void encodesScheduleVersionAndEntriesWithUtcTimes() {
    UUID versionId = UUID.randomUUID();
    var entry =
        new ScheduledMedia(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            now,
            now.plusSeconds(30),
            "http://minio/banner",
            "checksum",
            Type.IMAGE);
    var command =
        new CommandMessage(
            UUID.randomUUID(),
            deviceId,
            CommandType.PUBLISH_SCHEDULE,
            0,
            now,
            now.plusSeconds(120),
            new SchedulePayload(versionId, List.of(entry)));

    var json = new JsonMapper().readTree(handler.encode(command));
    var encoded = json.path("payload").path("entries").get(0);

    assertThat(json.path("type").asString()).isEqualTo("PUBLISH_SCHEDULE");
    assertThat(json.path("payload").path("scheduleVersionId").asString())
        .isEqualTo(versionId.toString());
    assertThat(encoded.path("entryId").asString()).isEqualTo(entry.entryId().toString());
    assertThat(encoded.path("mediaId").asString()).isEqualTo(entry.mediaId().toString());
    assertThat(encoded.path("campaignId").asString()).isEqualTo(entry.campaignId().toString());
    assertThat(encoded.path("startAt").asString()).isEqualTo(now.toString());
    assertThat(encoded.path("endAt").asString()).isEqualTo(entry.endAt().toString());
    assertThat(encoded.path("downloadUrl").asString()).isEqualTo(entry.downloadUrl());
    assertThat(encoded.path("mediaType").asString()).isEqualTo("IMAGE");
  }

  @Test
  void rejectsAnOversizedScheduleBeforePublishing() {
    var transport = new DeviceMqttTransport(handler, "tcp://127.0.0.1:1883", "", 32);
    var command =
        new CommandMessage(
            UUID.randomUUID(),
            deviceId,
            CommandType.PUBLISH_SCHEDULE,
            0,
            now,
            now.plusSeconds(120),
            new SchedulePayload(UUID.randomUUID(), List.of()));

    assertThatThrownBy(() -> transport.publish(command))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.COMMAND_PAYLOAD_TOO_LARGE));
  }

  @Test
  void forwardsHeartbeatAndAckWithTheTopicDeviceId() {
    handler.receive(topic("heartbeat"), heartbeat(deviceId), now);
    UUID commandId = UUID.randomUUID();
    handler.receive(
        topic("acknowledgements"),
        message(
            """
        {"deviceId":"%s","commandId":"%s","status":"SUCCEEDED","processedAt":"%s"}
        """
                .formatted(deviceId, commandId, now)),
        now);

    verify(telemetry).record(new Heartbeat(deviceId, now, "1.0"), now);
    verify(commands)
        .acknowledge(new Acknowledgement(commandId, deviceId, AckStatus.SUCCEEDED), now);
  }

  @Test
  void rejectsRetainedOversizeAndMismatchedMessages() {
    var retained = heartbeat(deviceId);
    retained.setRetained(true);
    handler.receive(topic("heartbeat"), retained, now);
    handler.receive(topic("heartbeat"), new MqttMessage(new byte[8193]), now);
    handler.receive(topic("heartbeat"), heartbeat(UUID.randomUUID()), now);
    handler.receive(topic("acknowledgements"), message("invalid JSON"), now);
    verifyNoInteractions(telemetry, commands);
  }

  private String topic(String suffix) {
    return "adsync/devices/" + deviceId + "/" + suffix;
  }

  private MqttMessage heartbeat(UUID id) {
    return message(
        """
        {"deviceId":"%s","sentAt":"%s","softwareVersion":"1.0","state":"ONLINE"}
        """
            .formatted(id, now));
  }

  private static MqttMessage message(String json) {
    return new MqttMessage(json.getBytes(StandardCharsets.UTF_8));
  }
}
