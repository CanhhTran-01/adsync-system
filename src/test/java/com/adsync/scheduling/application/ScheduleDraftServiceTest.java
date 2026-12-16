package com.adsync.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ScheduleDraftServiceTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final Window WINDOW = new Window(START, START.plusSeconds(60));
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
  private final List<UUID> campaignIds = List.of(UUID.randomUUID());
  private final ScheduleOptimizationService optimization = mock(ScheduleOptimizationService.class);
  private final ScheduleDrafts drafts = mock(ScheduleDrafts.class);
  private final ScheduleDraftService service = new ScheduleDraftService(optimization, drafts);

  @Test
  void persistsAssignedEntriesForTheCurrentUserAndReturnsUnassignedPlaybacks() {
    var assigned = new SchedulePlan.Entry(playback(), START, START.plusSeconds(10));
    var unassigned = playback();
    var plan = new SchedulePlan("0hard/-1soft", List.of(assigned), List.of(unassigned));
    var version =
        new ScheduleVersion(
            UUID.randomUUID(),
            5,
            ScheduleVersion.Status.DRAFT,
            plan.score(),
            user.id(),
            START,
            null,
            null);
    var saved = new Detail(version, List.of(ScheduleVersion.Entry.planned(assigned)));
    when(optimization.optimize(user, campaignIds, WINDOW)).thenReturn(plan);
    when(drafts.create(eq(user.id()), any(Instant.class), eq(plan.score()), eq(plan.entries())))
        .thenReturn(saved);

    var result = service.createDraft(user, campaignIds, WINDOW);

    assertThat(result.draft()).isSameAs(saved);
    assertThat(result.unassigned()).containsExactly(unassigned);
    var createdAt = ArgumentCaptor.forClass(Instant.class);
    var calls = inOrder(optimization, drafts);
    calls.verify(optimization).optimize(user, campaignIds, WINDOW);
    calls
        .verify(drafts)
        .create(eq(user.id()), createdAt.capture(), eq(plan.score()), eq(plan.entries()));
    assertThat(createdAt.getValue()).isEqualTo(createdAt.getValue().truncatedTo(ChronoUnit.MICROS));
  }

  @Test
  void doesNotWriteADraftWhenOptimizationFails() {
    var failure = new AppException(ErrorCode.CAMPAIGN_NOT_FOUND);
    when(optimization.optimize(user, campaignIds, WINDOW)).thenThrow(failure);

    assertThatThrownBy(() -> service.createDraft(user, campaignIds, WINDOW)).isSameAs(failure);
    verifyNoInteractions(drafts);
  }

  private Playback playback() {
    return new Playback(
        campaignIds.getFirst(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        WINDOW,
        10,
        1);
  }
}
