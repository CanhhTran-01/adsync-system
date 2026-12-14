package com.adsync.device.infrastructure;

import com.adsync.device.domain.Device.AckStatus;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.Play;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "device_commands")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class DeviceCommandEntity {
  static final int MAX_ATTEMPTS = 3;

  @Id private UUID id;
  private UUID deviceId;
  private String commandType;

  @JdbcTypeCode(SqlTypes.JSON)
  private Play payload;

  @Enumerated(EnumType.STRING)
  private CommandStatus status;

  private int attemptCount;
  private Instant nextAttemptAt;
  private Instant expiresAt;
  private Instant sentAt;
  private Instant acknowledgedAt;
  private Instant createdAt;
  private Instant updatedAt;

  @Column(columnDefinition = "text")
  private String lastError;

  DeviceCommandEntity(Command command) {
    id = command.id();
    deviceId = command.deviceId();
    commandType = "PLAY";
    payload = command.payload();
    status = command.status();
    expiresAt = command.expiresAt();
    createdAt = command.createdAt();
    updatedAt = createdAt;
    nextAttemptAt = createdAt;
  }

  Command toDomain() {
    return new Command(
        id,
        deviceId,
        payload,
        status,
        attemptCount,
        expiresAt,
        sentAt,
        acknowledgedAt,
        createdAt,
        lastError);
  }

  void claim(Instant now) {
    // Giãn thời gian giữa các lần gửi để chờ ACK của thiết bị.
    attemptCount++;
    nextAttemptAt = now.plusSeconds(10L * attemptCount);
    updatedAt = now;
  }

  void recordSent(int attempt, Instant now) {
    if (attempt == attemptCount && status.isActive()) {
      status = CommandStatus.SENT;
      sentAt = now;
      updatedAt = now;
    }
  }

  void acknowledge(AckStatus result, Instant now) {
    // ACK có thể tới trước khi luồng gửi kịp cập nhật SENT.
    if (!status.isActive()
        || attemptCount == 0
        || !now.isBefore(expiresAt)
        || result == AckStatus.RECEIVED) {
      return;
    }
    status =
        switch (result) {
          case SUCCEEDED -> CommandStatus.ACKNOWLEDGED;
          case EXPIRED -> CommandStatus.EXPIRED;
          default -> CommandStatus.FAILED;
        };
    sentAt = sentAt == null ? now : sentAt;
    acknowledgedAt = now;
    updatedAt = now;
    lastError = result == AckStatus.SUCCEEDED ? null : "DEVICE_" + result.name();
  }
}
