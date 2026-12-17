package com.adsync.device.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record Device(
    UUID id,
    String code,
    String name,
    UUID operatorUserId,
    MqttProvisioning mqttProvisioning,
    Instant lastSeenAt,
    String softwareVersion,
    Instant createdAt,
    int assignmentVersion) {
  public static final String CODE_PATTERN = "[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}";

  public record CatalogMetadataChanges(String deviceCode, String name) {}

  public Device withCatalogMetadata(String code, String name) {
    return new Device(
        id,
        code,
        name,
        operatorUserId,
        mqttProvisioning,
        lastSeenAt,
        softwareVersion,
        createdAt,
        assignmentVersion);
  }

  public enum Status {
    ONLINE,
    OFFLINE
  }

  public record MqttProvisioning(MqttProvisioningStatus status, Instant provisionedAt) {
    public static MqttProvisioning notRequested() {
      return new MqttProvisioning(MqttProvisioningStatus.NOT_REQUESTED, null);
    }
  }

  public enum MqttProvisioningStatus {
    NOT_REQUESTED,
    PENDING,
    PROVISIONED,
    FAILED
  }

  public record Heartbeat(UUID deviceId, Instant sentAt, String softwareVersion) {}

  public record Command(
      UUID id,
      UUID deviceId,
      CommandPayload payload,
      CommandStatus status,
      int attemptCount,
      Instant expiresAt,
      Instant sentAt,
      Instant acknowledgedAt,
      Instant createdAt,
      String lastError,
      int assignmentVersion) {
    public CommandType type() {
      return switch (payload) {
        case Play play -> CommandType.PLAY;
        case PublishSchedule schedule -> CommandType.PUBLISH_SCHEDULE;
      };
    }

    public record Reference(UUID deviceId, UUID commandId) {}
  }

  public enum CommandType {
    PLAY,
    PUBLISH_SCHEDULE
  }

  public sealed interface CommandPayload permits Play, PublishSchedule {}

  public record Play(UUID mediaId) implements CommandPayload {}

  public record PublishSchedule(UUID scheduleVersionId, List<Entry> entries)
      implements CommandPayload {
    public PublishSchedule {
      Objects.requireNonNull(scheduleVersionId);
      entries = List.copyOf(entries);
    }

    public record Entry(
        UUID entryId, UUID mediaId, UUID campaignId, Instant startAt, Instant endAt) {
      public Entry {
        Objects.requireNonNull(entryId);
        Objects.requireNonNull(mediaId);
        Objects.requireNonNull(campaignId);
        Objects.requireNonNull(startAt);
        if (!Objects.requireNonNull(endAt).isAfter(startAt)) {
          throw new IllegalArgumentException(
              "Schedule entry end time must be after its start time");
        }
      }
    }
  }

  public enum CommandStatus {
    PENDING,
    SENT,
    ACKNOWLEDGED,
    FAILED,
    EXPIRED;

    public boolean isActive() {
      return this == PENDING || this == SENT;
    }
  }

  public record Acknowledgement(UUID commandId, UUID deviceId, AckStatus status) {}

  public enum AckStatus {
    RECEIVED,
    SUCCEEDED,
    FAILED,
    REJECTED,
    EXPIRED
  }
}
