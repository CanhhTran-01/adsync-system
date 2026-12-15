package com.adsync.scheduling.infrastructure.timefold;

import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;
import ai.timefold.solver.core.api.score.stream.Joiners;

public class ScheduleConstraintProvider implements ConstraintProvider {
  @Override
  public Constraint[] defineConstraints(ConstraintFactory factory) {
    return new Constraint[] {
      overlappingPlaybacks(factory), outsideCampaignWindow(factory), unassignedPlaybacks(factory)
    };
  }

  private Constraint overlappingPlaybacks(ConstraintFactory factory) {
    return factory
        .forEachUniquePair(
            ScheduleAssignment.class,
            Joiners.equal(assignment -> assignment.getPlayback().deviceId()),
            Joiners.overlapping(ScheduleAssignment::getStartAt, ScheduleAssignment::endAt))
        .penalize(HardSoftScore.ONE_HARD)
        .asConstraint("Overlapping playbacks on the same device");
  }

  private Constraint outsideCampaignWindow(ConstraintFactory factory) {
    return factory
        .forEach(ScheduleAssignment.class)
        .filter(
            assignment -> {
              var window = assignment.getPlayback().campaignWindow();
              return assignment.getStartAt().isBefore(window.startAt())
                  || assignment.endAt().isAfter(window.endAt());
            })
        .penalize(HardSoftScore.ONE_HARD)
        .asConstraint("Playback outside its campaign window");
  }

  private Constraint unassignedPlaybacks(ConstraintFactory factory) {
    // Một lượt chưa xếp được ưu tiên hơn một lượt vi phạm ràng buộc cứng.
    return factory
        .forEachIncludingUnassigned(ScheduleAssignment.class)
        .filter(assignment -> assignment.getStartAt() == null)
        .penalize(HardSoftScore.ONE_SOFT)
        .asConstraint("Unassigned playback");
  }
}
