package com.adsync.scheduling.application;

import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ScheduleDrafts {
  Detail create(UUID createdBy, Instant createdAt, String score, List<SchedulePlan.Entry> entries);
}
