package com.adsync.scheduling.application;

import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ScheduleQueries {
  Page<ScheduleVersion> listForOwner(UUID ownerId, Pageable page);

  Optional<Detail> findOwnedDetail(UUID versionId, UUID ownerId);
}
