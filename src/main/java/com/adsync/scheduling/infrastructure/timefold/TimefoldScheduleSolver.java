package com.adsync.scheduling.infrastructure.timefold;

import ai.timefold.solver.core.api.domain.valuerange.ValueRange;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeFactory;
import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.solver.SolutionManager;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import com.adsync.scheduling.application.ScheduleSolver;
import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.SchedulePlan.Entry;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class TimefoldScheduleSolver implements ScheduleSolver {
  private final SolverFactory<SchedulePlanningProblem> factory =
      SolverFactory.create(
          new SolverConfig()
              .withSolutionClass(SchedulePlanningProblem.class)
              .withEntityClasses(ScheduleAssignment.class)
              .withConstraintProviderClass(ScheduleConstraintProvider.class)
              .withTerminationConfig(
                  new TerminationConfig()
                      .withSecondsSpentLimit(10L) // trần tối đa
                      .withUnimprovedSecondsSpentLimit(2L) // 2s không khá hơn thì dừng
                      .withBestScoreLimit("0hard/0soft"))); // hoàn hảo thì dừng

  @Override
  public SchedulePlan solve(Window window, List<Playback> playbacks) {
    if (playbacks.isEmpty()) {
      return new SchedulePlan(HardSoftScore.ZERO.toString(), List.of(), List.of());
    }

    List<ScheduleAssignment> assignments =
        playbacks.stream()
            .map(
                playback ->
                    new ScheduleAssignment(
                        UUID.randomUUID(), playback, startTimes(window, playback)))
            .toList();
    var solution = factory.buildSolver().solve(new SchedulePlanningProblem(assignments));
    if (PlaybackSpacing.spread(solution.getAssignments())) {
      // Chấm lại chính các mốc sẽ lưu, không dùng điểm cũ sau khi thay đổi lịch.
      SolutionManager.create(factory).update(solution);
    }
    if (!solution.getScore().isFeasible()) {
      throw new IllegalStateException("Timefold returned an infeasible schedule");
    }

    var entries = new ArrayList<Entry>();
    var unassigned = new ArrayList<Playback>();
    for (ScheduleAssignment assignment : solution.getAssignments()) {
      if (assignment.getStartAt() != null) {
        entries.add(
            new Entry(assignment.getPlayback(), assignment.getStartAt(), assignment.endAt()));
      } else if (!assignment.getPlayback().repeat()) {
        unassigned.add(assignment.getPlayback());
      }
    }
    entries.sort(
        Comparator.comparing(Entry::startAt).thenComparing(entry -> entry.playback().deviceId()));
    return new SchedulePlan(solution.getScore().toString(), entries, unassigned);
  }

  private static ValueRange<Instant> startTimes(Window window, Playback playback) {
    Window campaign = playback.campaignWindow();
    Instant start =
        window.startAt().isAfter(campaign.startAt()) ? window.startAt() : campaign.startAt();
    Instant end = window.endAt().isBefore(campaign.endAt()) ? window.endAt() : campaign.endAt();

    // Dùng chung mốc giây để nối các lượt phát, giữ biên sớm nhất nếu khung giờ quá sát.
    long offset = Duration.between(window.startAt(), start).getSeconds();
    Instant gridStart = window.startAt().plusSeconds(offset);
    if (gridStart.isBefore(start)
        && Duration.between(gridStart, end).getSeconds() > playback.durationSeconds()) {
      start = gridStart.plusSeconds(1);
    }

    long count =
        Math.max(0, Duration.between(start, end).getSeconds() - playback.durationSeconds() + 1);
    return ValueRangeFactory.createTemporalValueRange(
        start, start.plusSeconds(count), 1, ChronoUnit.SECONDS);
  }
}
