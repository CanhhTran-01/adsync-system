package com.adsync.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.AiCampaignReconciliationService.Update;
import com.adsync.ai.application.CampaignReconciliation.Actual;
import com.adsync.ai.application.CampaignReconciliation.DeviceDifference;
import com.adsync.ai.application.CampaignReconciliation.Planned;
import com.adsync.ai.application.CampaignReconciliation.Step;
import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceScheduleEvidence;
import com.adsync.device.application.DeviceScheduleEvidence.DevicePlan;
import com.adsync.device.application.PlaybackLogQueryService;
import com.adsync.device.application.PlaybackLogQueryService.CompletedByDevice;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

class AiCampaignReconciliationServiceTest {
  private static final Instant CAMPAIGN_START = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant CAMPAIGN_END = Instant.parse("2026-12-31T00:00:00Z");
  private static final Instant FROM = Instant.parse("2026-12-15T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-16T00:00:00Z");
  private final CurrentUser owner =
      new CurrentUser(UUID.randomUUID(), "owner@example.test", "Owner", Role.USER);
  private final UUID campaignId = UUID.randomUUID();
  private final UUID front = UUID.randomUUID();
  private final UUID back = UUID.randomUUID();
  private final UUID historical = UUID.randomUUID();
  private final CampaignService campaigns = mock(CampaignService.class);
  private final DeviceScheduleEvidence schedules = mock(DeviceScheduleEvidence.class);
  private final PlaybackLogQueryService playback = mock(PlaybackLogQueryService.class);
  private final CampaignReconciliationCommentary commentary =
      mock(CampaignReconciliationCommentary.class);
  private final CampaignReconciliationSessions sessions =
      mock(CampaignReconciliationSessions.class);
  private final AiCampaignReconciliationService service =
      new AiCampaignReconciliationService(campaigns, schedules, playback, commentary, sessions);

  @Test
  void combinesPerDeviceEvidenceAndUsesTheWholeCampaignForTheRemainingTarget() {
    long goal = Long.MAX_VALUE;
    arrange(goal);
    var updates =
        service
            .reconcile(owner, campaignId, FROM, TO, "  Chênh lệch  ", TO)
            .collectList()
            .block(Duration.ofSeconds(5));

    var saved = ArgumentCaptor.forClass(CampaignReconciliation.class);
    verify(sessions).save(eq(owner), saved.capture());
    var report = saved.getValue().report();
    assertThat(report.facts().target().playTarget()).isEqualTo(Long.toString(goal));
    assertThat(report.facts().planned()).isEqualTo(new Planned(8, 1, 1));
    assertThat(report.facts().actual()).isEqualTo(new Actual(6, 14, Long.toString(goal - 14), TO));
    assertThat(report.facts().devices())
        .containsExactly(
            new DeviceDifference(front, "Mặt trước", 8, 4, -4, FROM.minusSeconds(10)),
            new DeviceDifference(historical, "Thiết bị cũ", 0, 2, 2, null),
            new DeviceDifference(back, "Mặt sau", 0, 0, 0, null));
    assertThat(report.explanations()).hasSize(4);
    assertThat(report.note()).isEqualTo("Chênh lệch");
    assertThat(updates)
        .containsSubsequence(
            new Update.Progress(Step.TARGET, "completed"),
            new Update.Progress(Step.PLANNED, "completed"),
            new Update.Progress(Step.COMPLETED, "completed"),
            new Update.Progress(Step.DIFFERENCES, "completed"),
            new Update.Saving(),
            new Update.Saved(saved.getValue().id()));
  }

  @Test
  void preservesAnUnsetTargetAndFloorsAnExceededTargetAtZero() {
    for (Long goal : new Long[] {null, 10L}) {
      arrange(goal);
      var metrics =
          service
              .reconcile(owner, campaignId, FROM, TO, null, TO)
              .ofType(Update.Metrics.class)
              .filter(update -> update.step() == Step.COMPLETED)
              .blockFirst(Duration.ofSeconds(5));
      assertThat(metrics.counts()).isEqualTo(new Actual(6, 14, goal == null ? null : "0", TO));
    }
  }

  @Test
  void rejectsAnUnownedCampaignBeforeReadingEvidenceOrCallingAi() {
    when(campaigns.get(owner, campaignId))
        .thenThrow(new AppException(ErrorCode.CAMPAIGN_NOT_FOUND));

    assertThatThrownBy(() -> service.reconcile(owner, campaignId, FROM, TO, null, TO))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_FOUND));
    verifyNoInteractions(schedules, playback, commentary, sessions);
  }

  @Test
  void rejectsAnEmptyPeriodBeforeLookingUpTheCampaign() {
    assertThatThrownBy(
            () -> service.reconcile(owner, campaignId, FROM, FROM.plusNanos(10), null, TO))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(campaigns, schedules, playback, commentary, sessions);
  }

  private void arrange(Long goal) {
    var details =
        new Campaign.Details(
            UUID.randomUUID(), "Demo", null, CAMPAIGN_START, CAMPAIGN_END, 0, goal);
    var campaign =
        new Campaign(
            campaignId, owner.id(), details, Campaign.Status.DRAFT, CAMPAIGN_START, CAMPAIGN_START);
    when(campaigns.get(owner, campaignId))
        .thenReturn(new Campaign.Detail(campaign, List.of(front, back)));
    when(schedules.countCampaignPlan(owner, campaignId, FROM, TO))
        .thenReturn(
            List.of(
                new DevicePlan(front, "Mặt trước", 8, FROM.minusSeconds(10)),
                new DevicePlan(back, "Mặt sau", 0, null)));
    when(playback.countCompletedByCampaignAndDevice(
            owner, campaignId, FROM, TO, CAMPAIGN_START, TO))
        .thenReturn(
            List.of(
                new CompletedByDevice(front, "Mặt trước", 4, 10),
                new CompletedByDevice(historical, "Thiết bị cũ", 2, 4)));
    when(commentary.explain(any(), any(), any())).thenReturn(Flux.just("Có số liệu."));
  }
}
