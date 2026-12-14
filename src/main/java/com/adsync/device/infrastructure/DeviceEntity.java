package com.adsync.device.infrastructure;

import com.adsync.device.domain.Device;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
  private Instant lastSeenAt;
  private String softwareVersion;
  private Instant createdAt;

  Device toDomain() {
    return new Device(id, code, name, operatorUserId, lastSeenAt, softwareVersion, createdAt);
  }
}
