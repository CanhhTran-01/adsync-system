package com.adsync.scheduling.application;

import com.adsync.scheduling.domain.ScheduleVersion;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleLifecycle {
  Optional<ScheduleVersion> findOwnedForUpdate(UUID versionId, UUID ownerId);

  void save(ScheduleVersion version);
}
