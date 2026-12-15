package com.adsync.scheduling.infrastructure;

import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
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
@Table(name = "schedule_versions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class ScheduleVersionEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private int versionNumber;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Status status;

  private String solverScore;
  private UUID createdBy;

  @Column(nullable = false)
  private Instant createdAt;

  ScheduleVersionEntity(ScheduleVersion version) {
    id = version.id();
    versionNumber = version.versionNumber();
    status = version.status();
    solverScore = version.solverScore();
    createdBy = version.createdBy();
    createdAt = version.createdAt();
  }
}
