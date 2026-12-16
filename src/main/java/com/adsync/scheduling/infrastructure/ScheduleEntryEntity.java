package com.adsync.scheduling.infrastructure;

import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.EntryStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "schedule_entries")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class ScheduleEntryEntity {
  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "schedule_version_id", nullable = false)
  private ScheduleVersionEntity scheduleVersion;

  @Column(nullable = false)
  private UUID deviceId;

  @Column(nullable = false)
  private UUID campaignId;

  @Column(nullable = false)
  private UUID playlistId;

  @Column(nullable = false)
  private UUID mediaAssetId;

  @Column(nullable = false)
  private Instant startAt;

  @Column(nullable = false)
  private Instant endAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EntryStatus status;

  ScheduleEntryEntity(ScheduleVersionEntity scheduleVersion, Entry entry) {
    id = entry.id();
    this.scheduleVersion = scheduleVersion;
    deviceId = entry.deviceId();
    campaignId = entry.campaignId();
    playlistId = entry.playlistId();
    mediaAssetId = entry.mediaId();
    startAt = entry.startAt();
    endAt = entry.endAt();
    status = entry.status();
  }

  Entry toDomain() {
    return new Entry(id, deviceId, campaignId, playlistId, mediaAssetId, startAt, endAt, status);
  }
}
