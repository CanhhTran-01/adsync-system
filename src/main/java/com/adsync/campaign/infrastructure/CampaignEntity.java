package com.adsync.campaign.infrastructure;

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.Status;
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
import lombok.Setter;

@Entity
@Table(name = "campaigns")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class CampaignEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private UUID ownerUserId;

  @Column(nullable = false)
  private UUID playlistId;

  @Column(nullable = false)
  private String name;

  @Column(columnDefinition = "text")
  private String description;

  @Column(nullable = false)
  private Instant startAt;

  @Column(nullable = false)
  private Instant endAt;

  @Column(nullable = false)
  private int priority;

  private Long targetPlayCount;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Status status;

  @Column(nullable = false)
  private Instant createdAt;

  @Setter(AccessLevel.PACKAGE)
  @Column(nullable = false)
  private Instant updatedAt;

  CampaignEntity(Campaign campaign) {
    id = campaign.id();
    ownerUserId = campaign.ownerUserId();
    status = campaign.status();
    createdAt = campaign.createdAt();
    updateDetails(campaign.details(), campaign.updatedAt());
  }

  void updateDetails(Details details, Instant updatedAt) {
    playlistId = details.playlistId();
    name = details.name();
    description = details.description();
    startAt = details.startAt();
    endAt = details.endAt();
    priority = details.priority();
    targetPlayCount = details.targetPlayCount();
    this.updatedAt = updatedAt;
  }

  Campaign toDomain() {
    var details =
        new Details(playlistId, name, description, startAt, endAt, priority, targetPlayCount);
    return new Campaign(id, ownerUserId, details, status, createdAt, updatedAt);
  }
}
