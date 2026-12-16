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
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "schedule_versions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class ScheduleVersionEntity {
  @Getter(AccessLevel.PACKAGE)
  @Id
  private UUID id;

  @Column(nullable = false)
  private int versionNumber;

  @Getter(AccessLevel.PACKAGE)
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Status status;

  private String solverScore;
  private UUID createdBy;

  @Column(nullable = false)
  private Instant createdAt;

  private Instant approvedAt;
  private Instant publishedAt;

  ScheduleVersionEntity(ScheduleVersion version) {
    id = version.id();
    versionNumber = version.versionNumber();
    status = version.status();
    solverScore = version.solverScore();
    createdBy = version.createdBy();
    createdAt = version.createdAt();
    approvedAt = version.approvedAt();
    publishedAt = version.publishedAt();
  }

  ScheduleVersion toDomain() {
    return new ScheduleVersion(
        id, versionNumber, status, solverScore, createdBy, createdAt, approvedAt, publishedAt);
  }

  void updateLifecycle(ScheduleVersion version) {
    status = version.status();
    approvedAt = version.approvedAt();
    publishedAt = version.publishedAt();
  }

  void clearSolverScore() {
    solverScore = null;
  }
}
