package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceScheduleEvidence.DevicePlan;
import com.adsync.device.application.DeviceScheduleEvidence.Plans;
import com.adsync.device.application.PlaybackLogQueryService.CompletedByDevice;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeviceCampaignEvidenceTest {
  private static final Instant FROM = Instant.parse("2026-12-15T00:00:00Z");
  private static final Instant TO = FROM.plusSeconds(3600);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "User", Role.USER);
  private final CurrentUser admin =
      new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
  private final UUID campaign = UUID.randomUUID();
  private final UUID device = UUID.randomUUID();
  private final Plans plans = mock(Plans.class);
  private final PlaybackLogs playback = mock(PlaybackLogs.class);
  private final DeviceScheduleEvidence scheduleEvidence = new DeviceScheduleEvidence(plans);
  private final PlaybackLogQueryService playbackQueries = new PlaybackLogQueryService(playback);

  @Test
  void bothQueriesCarryTheOperatorAndTheCampaignToPersistence() {
    var devicePlan = new DevicePlan(device, "Demo", 3, FROM);
    var completions = new CompletedByDevice(device, "Demo", 2, 5);
    Instant goalStart = FROM.minusSeconds(3600);
    when(plans.countForOperator(user.id(), campaign, FROM, TO)).thenReturn(List.of(devicePlan));
    when(playback.countCompletedForCampaign(user.id(), campaign, FROM, TO, goalStart, TO))
        .thenReturn(List.of(completions));

    assertThat(scheduleEvidence.countCampaignPlan(user, campaign, FROM, TO))
        .containsExactly(devicePlan);
    assertThat(
            playbackQueries.countCompletedByCampaignAndDevice(
                user, campaign, FROM, TO, goalStart, TO))
        .containsExactly(completions);
  }

  @Test
  void adminCannotReadEitherCampaignEvidenceQuery() {
    assertThatThrownBy(() -> scheduleEvidence.countCampaignPlan(admin, campaign, FROM, TO))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    assertThatThrownBy(
            () ->
                playbackQueries.countCompletedByCampaignAndDevice(
                    admin, campaign, FROM, TO, FROM, TO))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(plans, playback);
  }
}
