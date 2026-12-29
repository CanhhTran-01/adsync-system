package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.adsync.device.domain.Device.AckStatus;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.CommandType;
import com.adsync.device.domain.Device.Play;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.device.infrastructure.DeviceCommandEntity.StoredPayload;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeviceCommandEntityTest {
  private final Instant now = Instant.parse("2026-12-14T04:00:00Z");
  private final Command queued =
      new Command(
          UUID.randomUUID(),
          UUID.randomUUID(),
          new Play(UUID.randomUUID()),
          CommandStatus.PENDING,
          0,
          now.plusSeconds(120),
          null,
          null,
          now,
          null,
          3);
  private final DeviceCommandEntity entity = new DeviceCommandEntity(queued);

  @Test
  void successAckCanArriveBeforeSentAndIsAppliedOnce() {
    entity.claim(now);
    entity.acknowledge(AckStatus.SUCCEEDED, now.plusSeconds(1));
    entity.recordSent(1, now.plusSeconds(2));
    entity.acknowledge(AckStatus.FAILED, now.plusSeconds(3));

    assertThat(entity.toDomain().status()).isEqualTo(CommandStatus.ACKNOWLEDGED);
    assertThat(entity.toDomain().acknowledgedAt()).isEqualTo(now.plusSeconds(1));
  }

  @Test
  void ignoresAckBeforeAttemptAndAfterExpiry() {
    entity.acknowledge(AckStatus.SUCCEEDED, now);
    assertThat(entity.toDomain().status()).isEqualTo(CommandStatus.PENDING);

    entity.claim(now);
    entity.recordSent(1, now);
    entity.acknowledge(AckStatus.SUCCEEDED, queued.expiresAt());

    assertThat(entity.toDomain().status()).isEqualTo(CommandStatus.SENT);
    assertThat(entity.toDomain().acknowledgedAt()).isNull();
  }

  @Test
  void receivedAckDoesNotFinishCommandAndRetryUsesTheSameId() {
    entity.claim(now);
    entity.recordSent(1, now);
    entity.acknowledge(AckStatus.RECEIVED, now.plusSeconds(1));
    entity.claim(now.plusSeconds(10));

    assertThat(entity.toDomain().id()).isEqualTo(queued.id());
    assertThat(entity.toDomain().status()).isEqualTo(CommandStatus.SENT);
    assertThat(entity.toDomain().attemptCount()).isEqualTo(2);
  }

  @Test
  void keepsTheLastPlayAttemptOpenForSlowDownloadsUntilExpiry() {
    entity.claim(now);
    assertThat(entity).extracting("nextAttemptAt").isEqualTo(now.plusSeconds(10));
    entity.claim(now.plusSeconds(10));
    assertThat(entity).extracting("nextAttemptAt").isEqualTo(now.plusSeconds(30));
    entity.claim(now.plusSeconds(30));
    entity.recordSent(3, now.plusSeconds(30));
    assertThat(entity).extracting("nextAttemptAt").isEqualTo(queued.expiresAt());

    entity.acknowledge(AckStatus.SUCCEEDED, now.plusSeconds(75));
    assertThat(entity.toDomain().attemptCount()).isEqualTo(3);
    assertThat(entity.toDomain().status()).isEqualTo(CommandStatus.ACKNOWLEDGED);
  }

  @Test
  void preservesTheExistingPlayPayloadFormat() throws JsonProcessingException {
    var json = new JsonMapper();
    var play = (Play) queued.payload();
    var stored = "{\"mediaId\":\"%s\"}".formatted(play.mediaId());

    assertThat(json.writeValueAsString(StoredPayload.from(play))).isEqualTo(stored);
    assertThat(json.readValue(stored, StoredPayload.class).toDomain(CommandType.PLAY))
        .isEqualTo(play);
    assertThat(entity.toDomain()).isEqualTo(queued);
  }

  @Test
  void persistsScheduleMetadataAndUsesTheSameApplicationAcknowledgement()
      throws JsonProcessingException {
    var schedule =
        new PublishSchedule(
            UUID.randomUUID(),
            List.of(
                new PublishSchedule.Entry(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    now,
                    now.plusSeconds(30))));
    var command =
        new Command(
            queued.id(),
            queued.deviceId(),
            schedule,
            CommandStatus.PENDING,
            0,
            queued.expiresAt(),
            null,
            null,
            now,
            null,
            0);
    var scheduled = new DeviceCommandEntity(command);
    var json = new JsonMapper();
    var stored = json.writeValueAsString(StoredPayload.from(schedule));

    assertThat(stored).doesNotContain("downloadUrl", "checksumSha256");
    assertThat(json.readTree(stored).path("entries").get(0).path("startAt").asText())
        .isEqualTo(now.toString());
    assertThat(json.readValue(stored, StoredPayload.class).toDomain(CommandType.PUBLISH_SCHEDULE))
        .isEqualTo(schedule);
    assertThat(scheduled.toDomain()).isEqualTo(command);
    scheduled.claim(now);
    scheduled.acknowledge(AckStatus.SUCCEEDED, now.plusSeconds(1));
    scheduled.recordFailure(1, "COMMAND_PAYLOAD_TOO_LARGE", now.plusSeconds(2));
    assertThat(scheduled.toDomain().status()).isEqualTo(CommandStatus.ACKNOWLEDGED);
  }
}
