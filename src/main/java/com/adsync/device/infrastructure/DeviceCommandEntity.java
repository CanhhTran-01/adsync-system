package com.adsync.device.infrastructure;

import com.adsync.device.domain.Device.AckStatus;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandPayload;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.CommandType;
import com.adsync.device.domain.Device.Play;
import com.adsync.device.domain.Device.PublishSchedule;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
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
  private int assignmentVersion;

  @Enumerated(EnumType.STRING)
  @Column(length = 32)
  private CommandType commandType;

  @JdbcTypeCode(SqlTypes.JSON)
  private StoredPayload payload;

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
    assignmentVersion = command.assignmentVersion();
    commandType = command.type();
    payload = StoredPayload.from(command.payload());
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
        payload.toDomain(commandType),
        status,
        attemptCount,
        expiresAt,
        sentAt,
        acknowledgedAt,
        createdAt,
        lastError,
        assignmentVersion);
  }

  void claim(Instant now) {
    // Giãn thời gian giữa các lần gửi để chờ ACK của thiết bị.
    attemptCount++;
    // Sau lần gửi PLAY cuối, thiết bị có thể vẫn đang tải và kiểm tra video.
    nextAttemptAt =
        commandType == CommandType.PLAY && attemptCount == MAX_ATTEMPTS
            ? expiresAt
            : now.plusSeconds(10L * attemptCount);
    updatedAt = now;
  }

  void recordSent(int attempt, Instant now) {
    if (attempt == attemptCount && status.isActive()) {
      status = CommandStatus.SENT;
      sentAt = now;
      updatedAt = now;
    }
  }

  void recordFailure(int attempt, String reason, Instant now) {
    if (attempt == attemptCount && status.isActive()) {
      status = CommandStatus.FAILED;
      lastError = reason;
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

  // Giữ payload PLAY cũ dưới dạng {mediaId}. Lịch chỉ lưu metadata, URL được ký khi gửi.
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record StoredPayload(UUID mediaId, UUID scheduleVersionId, List<StoredEntry> entries) {
    static StoredPayload from(CommandPayload payload) {
      return switch (payload) {
        case Play play -> new StoredPayload(play.mediaId(), null, null);
        case PublishSchedule schedule ->
            new StoredPayload(
                null,
                schedule.scheduleVersionId(),
                schedule.entries().stream().map(StoredEntry::from).toList());
      };
    }

    CommandPayload toDomain(CommandType type) {
      return switch (type) {
        case PLAY -> new Play(mediaId);
        case PUBLISH_SCHEDULE ->
            new PublishSchedule(
                scheduleVersionId, entries.stream().map(StoredEntry::toDomain).toList());
      };
    }
  }

  record StoredEntry(UUID entryId, UUID mediaId, UUID campaignId, String startAt, String endAt) {
    static StoredEntry from(PublishSchedule.Entry entry) {
      return new StoredEntry(
          entry.entryId(),
          entry.mediaId(),
          entry.campaignId(),
          entry.startAt().toString(),
          entry.endAt().toString());
    }

    PublishSchedule.Entry toDomain() {
      return new PublishSchedule.Entry(
          entryId, mediaId, campaignId, Instant.parse(startAt), Instant.parse(endAt));
    }
  }
}
