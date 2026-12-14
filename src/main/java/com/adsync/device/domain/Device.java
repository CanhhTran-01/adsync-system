package com.adsync.device.domain;

import java.time.Instant;
import java.util.UUID;

public record Device(
    UUID id,
    String code,
    String name,
    UUID operatorUserId,
    ApprovalStatus approvalStatus,
    MqttProvisioning mqttProvisioning,
    Instant lastSeenAt,
    String softwareVersion,
    Instant createdAt) {

  public enum Status {
    ONLINE,
    OFFLINE
  }

  public enum ApprovalStatus {
    PENDING,
    APPROVED,
    REJECTED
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
      Play payload,
      CommandStatus status,
      int attemptCount,
      Instant expiresAt,
      Instant sentAt,
      Instant acknowledgedAt,
      Instant createdAt,
      String lastError) {}

  public record Play(UUID mediaId) {}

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
