package com.adsync.scheduling.infrastructure.timefold;

import static ai.timefold.solver.core.api.score.stream.ConstraintCollectors.count;
import static ai.timefold.solver.core.api.score.stream.ConstraintCollectors.sum;

import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;
import ai.timefold.solver.core.api.score.stream.Joiners;

public class ScheduleConstraintProvider implements ConstraintProvider {
  @Override
  public Constraint[] defineConstraints(ConstraintFactory factory) {
    return new Constraint[] {
      overlappingPlaybacks(factory),
      outsideCampaignWindow(factory),
      unassignedPlaybacks(factory),
      campaignPlayTarget(factory)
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
        .filter(assignment -> assignment.getStartAt() == null && !assignment.getPlayback().repeat())
        .penalize(HardSoftScore.ONE_SOFT, assignment -> assignment.getPlayback().priorityWeight())
        .asConstraint("Unassigned playback");
  }

  private Constraint campaignPlayTarget(ConstraintFactory factory) {
    return factory
        .forEachIncludingUnassigned(ScheduleAssignment.class)
        .filter(assignment -> assignment.getPlayback().target().count() > 0)
        .groupBy(
            assignment -> assignment.getPlayback().target(),
            count(),
            sum(assignment -> assignment.getStartAt() == null ? 0 : 1),
            sum(
                assignment ->
                    assignment.getStartAt() != null && assignment.getPlayback().repeat() ? 1 : 0))
        .penalize(
            HardSoftScore.ONE_SOFT,
            (target, candidates, planned, repeats) -> {
              // Chỉ tính phần mục tiêu mà danh sách ứng viên có thể tác động.
              long goal = Math.min(target.count(), candidates);
              long missing = Math.max(0, goal - planned);
              long excessRepeats = Math.min(repeats, Math.max(0, planned - goal));
              return missing + excessRepeats;
            })
        .asConstraint("Campaign play target");
  }
}
