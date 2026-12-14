package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.adsync.device.domain.Device.AckStatus;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.Play;
import java.time.Instant;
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
          null);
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
}
