package com.adsync.scheduling.infrastructure;

import com.adsync.scheduling.application.ScheduleLifecycle;
import com.adsync.scheduling.domain.ScheduleVersion;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class ScheduleLifecyclePersistence implements ScheduleLifecycle {
  private final JpaScheduleVersions versions;
  private final EntityManager entityManager;

  @Override
  public Optional<ScheduleVersion> findOwnedForUpdate(UUID versionId, UUID ownerId) {
    return versions.lockOwnedVersion(versionId, ownerId).map(ScheduleVersionEntity::toDomain);
  }

  @Override
  public void save(ScheduleVersion version) {
    entityManager.getReference(ScheduleVersionEntity.class, version.id()).updateLifecycle(version);
  }
}
