package com.adsync.campaign.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "campaign_devices")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class CampaignDeviceEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private UUID campaignId;

  @Getter(AccessLevel.PACKAGE)
  @Column(nullable = false)
  private UUID deviceId;

  CampaignDeviceEntity(UUID campaignId, UUID deviceId) {
    id = UUID.randomUUID();
    this.campaignId = campaignId;
    this.deviceId = deviceId;
  }
}
