package com.adsync.scheduling.infrastructure.timefold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import ai.timefold.solver.core.api.domain.valuerange.ValueRangeFactory;
import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.solver.SolutionManager;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ScheduleConstraintProviderTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final UUID DEVICE = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SECOND_DEVICE = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final SolverFactory<SchedulePlanningProblem> SOLVER_FACTORY =
      SolverFactory.create(
          new SolverConfig()
              .withSolutionClass(SchedulePlanningProblem.class)
              .withEntityClasses(ScheduleAssignment.class)
              .withConstraintProviderClass(ScheduleConstraintProvider.class)
              .withTerminationConfig(
                  new TerminationConfig()
                      .withScoreCalculationCountLimit(500L)
                      .withBestScoreLimit("0hard/0soft")));
  private static final SolutionManager<SchedulePlanningProblem, HardSoftScore> SCORES =
      SolutionManager.create(SOLVER_FACTORY);

  @ParameterizedTest
  @CsvSource({"true, 30, -1", "false, 30, 0", "true, 60, 0"})
  void onlyPenalizesOverlapOnTheSameDevice(
      boolean sameDevice, int secondStartOffset, long expectedHardScore) {
    var first = assignment(DEVICE, START, START.plusSeconds(120), 60);
    var second = assignment(sameDevice ? DEVICE : SECOND_DEVICE, START, START.plusSeconds(120), 60);
    var secondStart = START.plusSeconds(secondStartOffset);
    first.setStartAt(START);
    second.setStartAt(secondStart);

    var problem = new SchedulePlanningProblem(List.of(first, second));

    assertThat(SCORES.update(problem)).isEqualTo(HardSoftScore.ofHard(expectedHardScore));
  }

  @ParameterizedTest
  @ValueSource(ints = {-1, 1})
  void penalizesPlaybackThatStartsBeforeOrEndsAfterItsCampaign(int startOffset) {
    var assignment = assignment(DEVICE, START, START.plusSeconds(60), 60);
    var candidate = START.plusSeconds(startOffset);
    assignment.setStartAt(candidate);

    var problem = new SchedulePlanningProblem(List.of(assignment));

    assertThat(SCORES.update(problem)).isEqualTo(HardSoftScore.ofHard(-1));
  }

  @Test
  void solvesTwoCampaignsWithOverlappingWindowsOnTheSameDevice() {
    var middle = START.plusSeconds(30);
    var next = START.plusSeconds(60);
    var first = assignment(DEVICE, START, next, 60);
    var second = assignment(DEVICE, middle, START.plusSeconds(120), 60);
    var problem = new SchedulePlanningProblem(List.of(first, second));

    var solution = SOLVER_FACTORY.buildSolver().solve(problem);

    assertThat(solution.getScore()).isEqualTo(HardSoftScore.ZERO);
    assertThat(solution.getAssignments())
        .extracting(ScheduleAssignment::getStartAt)
        .containsExactly(START, next);
  }

  @Test
  void leavesAPlaybackUnassignedWhenTheDeviceHasNoOtherFeasibleStart() {
    var end = START.plusSeconds(60);
    var problem =
        new SchedulePlanningProblem(
            List.of(assignment(DEVICE, START, end, 60), assignment(DEVICE, START, end, 60)));

    var solution = SOLVER_FACTORY.buildSolver().solve(problem);

    assertThat(solution.getScore()).isEqualTo(HardSoftScore.ofSoft(-1));
    assertThat(solution.getAssignments())
        .extracting(ScheduleAssignment::getStartAt)
        .containsExactlyInAnyOrder(START, null);
  }

  @Test
  void rejectsNonPositivePlaybackDuration() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> assignment(DEVICE, START, START.plusSeconds(60), 0));
  }

  private static ScheduleAssignment assignment(
      UUID device, Instant campaignStart, Instant campaignEnd, int durationSeconds) {
    return new ScheduleAssignment(
        UUID.randomUUID(),
        new Playback(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            device,
            new Window(campaignStart, campaignEnd),
            durationSeconds,
            1),
        ValueRangeFactory.createTemporalValueRange(
            campaignStart.minusSeconds(1), campaignEnd.plusSeconds(1), 1, ChronoUnit.SECONDS));
  }
}
