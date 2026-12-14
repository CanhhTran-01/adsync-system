package com.adsync.device.infrastructure;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.device.domain.Device.MqttProvisioningStatus;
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

@Entity
@Table(name = "devices")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class DeviceEntity {
  @Id private UUID id;

  @Column(name = "device_code")
  private String code;

  private String name;
  private UUID operatorUserId;

  @Enumerated(EnumType.STRING)
  @Column(name = "approval_status", nullable = false, length = 16)
  private ApprovalStatus approvalStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "mqtt_provisioning_status", nullable = false, length = 16)
  private MqttProvisioningStatus mqttProvisioningStatus;

  @Column(name = "mqtt_provisioned_at")
  private Instant mqttProvisionedAt;

  private Instant lastSeenAt;
  private String softwareVersion;
  private Instant createdAt;

  Device toDomain() {
    return new Device(
        id,
        code,
        name,
        operatorUserId,
        approvalStatus,
        new MqttProvisioning(mqttProvisioningStatus, mqttProvisionedAt),
        lastSeenAt,
        softwareVersion,
        createdAt);
  }
}
