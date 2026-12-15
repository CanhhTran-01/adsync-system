package com.adsync.scheduling.infrastructure.timefold;

import ai.timefold.solver.core.api.domain.solution.PlanningEntityCollectionProperty;
import ai.timefold.solver.core.api.domain.solution.PlanningScore;
import ai.timefold.solver.core.api.domain.solution.PlanningSolution;
import ai.timefold.solver.core.api.score.HardSoftScore;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@PlanningSolution
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SchedulePlanningProblem {
  @PlanningEntityCollectionProperty private List<ScheduleAssignment> assignments;

  @Setter @PlanningScore private HardSoftScore score;

  public SchedulePlanningProblem(List<ScheduleAssignment> assignments) {
    this.assignments = List.copyOf(assignments);
  }
}
