package com.adsync.scheduling.infrastructure.timefold;

import ai.timefold.solver.core.api.domain.common.PlanningId;
import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.valuerange.ValueRange;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeProvider;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@PlanningEntity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScheduleAssignment {
  @PlanningId private UUID id;
  private Playback playback;

  @ValueRangeProvider(id = "startTimes")
  private ValueRange<Instant> startTimes;

  @Setter
  @PlanningVariable(valueRangeProviderRefs = "startTimes", allowsUnassigned = true)
  private Instant startAt;

  public ScheduleAssignment(UUID id, Playback playback, ValueRange<Instant> startTimes) {
    this.id = id;
    this.playback = playback;
    this.startTimes = startTimes;
  }

  public Instant endAt() {
    return startAt == null ? null : startAt.plusSeconds(playback.durationSeconds());
  }
}
