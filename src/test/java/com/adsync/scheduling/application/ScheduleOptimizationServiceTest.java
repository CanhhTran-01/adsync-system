package com.adsync.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist.Item;
import com.adsync.content.domain.Playlist.PlaybackItem;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.application.ScheduleInputService.Input;
import com.adsync.scheduling.domain.SchedulePlan.Entry;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import com.adsync.scheduling.infrastructure.timefold.TimefoldScheduleSolver;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class ScheduleOptimizationServiceTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final UUID DEVICE = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
  private final ScheduleInputService inputs = mock(ScheduleInputService.class);

  @Test
  void schedulesCampaignsBackToBackWithinTheRequestAndCampaignWindows() {
    Instant start = START.plusNanos(123_456_000);
    Instant end = start.plusSeconds(20);
    var window = new Window(start.plusNanos(789), end.plusNanos(789));
    var first = campaign(START.minusSeconds(20), start.plusSeconds(10));
    var second = campaign(START.plusSeconds(5), START.plusSeconds(30));
    given(first, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));
    given(second, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(first.id(), second.id()), window);

    assertThat(plan.score()).isEqualTo("0hard/0soft");
    assertThat(plan.unassigned()).isEmpty();
    assertThat(plan.entries())
        .extracting(entry -> entry.playback().campaignId(), Entry::startAt, Entry::endAt)
        .containsExactly(
            tuple(first.id(), start, start.plusSeconds(10)),
            tuple(second.id(), start.plusSeconds(10), end));
  }

  @Test
  void schedulesCampaignsBackToBackOnOneScreenWhileAnotherScreenPlaysInParallel() {
    Instant middle = START.plusSeconds(10);
    Instant end = START.plusSeconds(20);
    UUID otherScreen = UUID.randomUUID();
    var first = campaign(START, middle);
    var next = campaign(START, end);
    var parallel = campaign(START, end);
    given(first, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));
    given(next, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));
    given(parallel, List.of(otherScreen), item(UUID.randomUUID(), Type.VIDEO, 1, 20));

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(first.id(), next.id(), parallel.id()), new Window(START, end));

    assertThat(plan.score()).isEqualTo("0hard/0soft");
    assertThat(plan.unassigned()).isEmpty();
    assertThat(plan.entries())
        .extracting(
            entry -> entry.playback().campaignId(),
            entry -> entry.playback().deviceId(),
            Entry::startAt,
            Entry::endAt)
        .containsExactlyInAnyOrder(
            tuple(first.id(), DEVICE, START, middle),
            tuple(next.id(), DEVICE, middle, end),
            tuple(parallel.id(), otherScreen, START, end));
  }

  @ParameterizedTest
  @CsvSource({"1, 5", "-5, -1", "-2147483648, 2147483647"})
  void prefersTheHigherPriorityCampaignWhenOnlyOnePlaybackFits(int lower, int higher) {
    var end = START.plusSeconds(10);
    var lowerPriority = campaign(START, end, lower);
    var higherPriority = campaign(START, end, higher);
    given(lowerPriority, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));
    given(higherPriority, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(
                user, List.of(lowerPriority.id(), higherPriority.id()), new Window(START, end));

    assertThat(plan.score()).isEqualTo("0hard/-1soft");
    assertThat(plan.entries())
        .extracting(entry -> entry.playback().campaignId())
        .containsExactly(higherPriority.id());
    assertThat(plan.unassigned())
        .extracting(Playback::campaignId)
        .containsExactly(lowerPriority.id());
  }

  @Test
  void spacesThreePlaysAcrossTheRequestedTwoHours() {
    var campaign = campaign(START.minusSeconds(90), START.plusSeconds(9000), 0, 3L);
    given(campaign, List.of(DEVICE), item(UUID.randomUUID(), Type.IMAGE, 1, null));
    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(campaign.id()), new Window(START, START.plusSeconds(7200)));
    assertThat(plan.entries())
        .extracting(Entry::startAt)
        .containsExactly(START, START.plusSeconds(2400), START.plusSeconds(4800));
    assertThat(plan.score()).isEqualTo("0hard/0soft");
    assertThat(plan.unassigned()).isEmpty();
  }

  @Test
  void respectsTheCampaignWindowAndAnOccupiedSlotWhenSpreading() {
    var campaign = campaign(START, START.plusSeconds(120), 0, 3L);
    var fixed = campaign(START.plusSeconds(40), START.plusSeconds(50));
    given(campaign, List.of(DEVICE), item(UUID.randomUUID(), Type.IMAGE, 1, null));
    given(fixed, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));
    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(
                user,
                List.of(campaign.id(), fixed.id()),
                new Window(START.minusSeconds(60), START.plusSeconds(180)));
    assertThat(plan.entries())
        .extracting(Entry::startAt)
        .containsExactly(
            START, START.plusSeconds(30), START.plusSeconds(40), START.plusSeconds(80));
    assertThat(plan.score()).isEqualTo("0hard/0soft");
  }

  @Test
  void addsRepeatsOnlyUntilTheCampaignMeetsItsTargetAcrossDevices() {
    var campaign = campaign(START, START.plusSeconds(30), 0, 3L);
    var secondDevice = UUID.randomUUID();
    var video = item(UUID.randomUUID(), Type.VIDEO, 1, 10);
    given(campaign, List.of(DEVICE, secondDevice), video);

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(campaign.id()), campaignWindow(campaign));

    assertThat(plan.score()).isEqualTo("0hard/0soft");
    assertThat(plan.entries()).hasSize(3);
    assertThat(plan.entries())
        .extracting(entry -> entry.playback().deviceId())
        .contains(DEVICE, secondDevice);
    assertThat(plan.entries().stream().filter(entry -> entry.playback().repeat())).hasSize(1);
    assertThat(plan.unassigned()).isEmpty();
  }

  @Test
  void fillsTheTargetOnTheDeviceThatHasRoomForARepeat() {
    var end = START.plusSeconds(20);
    var competing = campaign(START, end, 10);
    var targeted = campaign(START, end, 0, 2L);
    var secondDevice = UUID.randomUUID();
    given(competing, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 20));
    given(targeted, List.of(DEVICE, secondDevice), item(UUID.randomUUID(), Type.VIDEO, 1, 10));

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(competing.id(), targeted.id()), new Window(START, end));

    assertThat(plan.entries())
        .extracting(entry -> entry.playback().campaignId(), entry -> entry.playback().deviceId())
        .containsExactlyInAnyOrder(
            tuple(competing.id(), DEVICE),
            tuple(targeted.id(), secondDevice),
            tuple(targeted.id(), secondDevice));
    assertThat(plan.unassigned()).extracting(Playback::deviceId).containsExactly(DEVICE);
  }

  @Test
  void prefersMeetingAPlayTargetWhenPressuredByACampaignWithTheSamePriority() {
    var end = START.plusSeconds(10);
    var untargeted = campaign(START, end);
    var targeted = campaign(START, end, 0, 1L);
    given(untargeted, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));
    given(targeted, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, 10));

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(untargeted.id(), targeted.id()), new Window(START, end));

    assertThat(plan.score()).isEqualTo("0hard/-1soft");
    assertThat(plan.entries())
        .extracting(entry -> entry.playback().campaignId())
        .containsExactly(targeted.id());
  }

  @Test
  void boundsTheNumberOfRepeatCandidatesForAHugePlayTarget() {
    var campaign = campaign(START, START.plusSeconds(86_400), 0, Long.MAX_VALUE);
    var longVideo = item(UUID.randomUUID(), Type.VIDEO, 1, 30);
    var shortVideo = item(UUID.randomUUID(), Type.VIDEO, 2, 10);
    given(campaign, List.of(DEVICE), longVideo, shortVideo);
    var solver = mock(ScheduleSolver.class);
    Window window = campaignWindow(campaign);

    new ScheduleOptimizationService(inputs, solver).optimize(user, List.of(campaign.id()), window);

    var playbacks = ArgumentCaptor.<List<Playback>>captor();
    verify(solver).solve(eq(window), playbacks.capture());
    assertThat(playbacks.getValue()).hasSize(130);
    assertThat(playbacks.getValue().stream().filter(Playback::repeat))
        .hasSize(128)
        .allSatisfy(
            playback -> assertThat(playback.mediaId()).isEqualTo(shortVideo.item().mediaId()));
  }

  @Test
  void preservesRepeatedItemsForEachTargetAndUsesTheImageDuration() {
    var campaign = campaign(START, START.plusSeconds(20));
    UUID secondDevice = UUID.randomUUID();
    UUID mediaId = UUID.randomUUID();
    var first = item(mediaId, Type.IMAGE, 1, null);
    var repeated = item(mediaId, Type.IMAGE, 2, null);
    given(campaign, List.of(DEVICE, secondDevice), first, repeated);

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(user, List.of(campaign.id(), campaign.id()), campaignWindow(campaign));

    assertThat(plan.unassigned()).isEmpty();
    assertThat(plan.entries())
        .allSatisfy(entry -> assertThat(entry.endAt()).isEqualTo(entry.startAt().plusSeconds(10)))
        .extracting(
            entry -> entry.playback().playlistItemId(), entry -> entry.playback().deviceId())
        .containsExactlyInAnyOrder(
            tuple(first.item().id(), DEVICE), tuple(repeated.item().id(), DEVICE),
            tuple(first.item().id(), secondDevice), tuple(repeated.item().id(), secondDevice));
    verify(inputs).load(user, campaign.id());
  }

  @Test
  void retainsUnassignedPlaybacksAndFindsAnExactStartInATightWindow() {
    var start = START.plusNanos(500_000_000);
    var shortCampaign = campaign(start, start.plusSeconds(10));
    var futureCampaign = campaign(START.plusSeconds(60), START.plusSeconds(120));
    var fits = item(UUID.randomUUID(), Type.VIDEO, 1, 10);
    var tooLong = item(UUID.randomUUID(), Type.VIDEO, 2, 11);
    var outside = item(UUID.randomUUID(), Type.VIDEO, 1, 10);
    given(shortCampaign, List.of(DEVICE), fits, tooLong);
    given(futureCampaign, List.of(DEVICE), outside);

    var plan =
        new ScheduleOptimizationService(inputs, new TimefoldScheduleSolver())
            .optimize(
                user,
                List.of(shortCampaign.id(), futureCampaign.id()),
                new Window(START, START.plusSeconds(20)));

    assertThat(plan.score()).isEqualTo("0hard/-2soft");
    assertThat(plan.entries())
        .singleElement()
        .satisfies(
            entry -> {
              assertThat(entry.playback().mediaId()).isEqualTo(fits.item().mediaId());
              assertThat(entry.startAt()).isEqualTo(start);
            });
    assertThat(plan.unassigned())
        .extracting(Playback::mediaId)
        .containsExactlyInAnyOrder(tooLong.item().mediaId(), outside.item().mediaId());
  }

  @ParameterizedTest
  @ValueSource(longs = {0, 999})
  void rejectsAPlanningWindowThatDoesNotAdvanceAtDatabasePrecision(long offsetNanos) {
    var solver = mock(ScheduleSolver.class);
    var service = new ScheduleOptimizationService(inputs, solver);

    assertThatThrownBy(
            () ->
                service.optimize(
                    user,
                    List.of(UUID.randomUUID()),
                    new Window(START, START.plusNanos(offsetNanos))))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(inputs, solver);
  }

  @Test
  void stopsBeforeSolvingIfACampaignCannotBeAccessed() {
    var campaignId = UUID.randomUUID();
    var error = new AppException(ErrorCode.CAMPAIGN_NOT_FOUND);
    when(inputs.load(user, campaignId)).thenThrow(error);
    var solver = mock(ScheduleSolver.class);
    var service = new ScheduleOptimizationService(inputs, solver);

    assertThatThrownBy(
            () ->
                service.optimize(
                    user, List.of(campaignId), new Window(START, START.plusSeconds(60))))
        .isSameAs(error);
    verifyNoInteractions(solver);
  }

  @Test
  void rejectsVideoWithoutAPlaybackDuration() {
    var campaign = campaign(START, START.plusSeconds(60));
    given(campaign, List.of(DEVICE), item(UUID.randomUUID(), Type.VIDEO, 1, null));
    var solver = mock(ScheduleSolver.class);
    var service = new ScheduleOptimizationService(inputs, solver);

    assertThatThrownBy(
            () -> service.optimize(user, List.of(campaign.id()), campaignWindow(campaign)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_MEDIA));
    verifyNoInteractions(solver);
  }

  private Campaign campaign(Instant start, Instant end) {
    return campaign(start, end, 0);
  }

  private Campaign campaign(Instant start, Instant end, int priority) {
    return campaign(start, end, priority, null);
  }

  private Campaign campaign(Instant start, Instant end, int priority, Long targetPlayCount) {
    return new Campaign(
        UUID.randomUUID(),
        user.id(),
        new Details(UUID.randomUUID(), "Demo", null, start, end, priority, targetPlayCount),
        Campaign.Status.DRAFT,
        START,
        START);
  }

  private void given(Campaign campaign, List<UUID> deviceIds, PlaybackItem... items) {
    when(inputs.load(user, campaign.id()))
        .thenReturn(new Input(campaign, deviceIds, List.of(items)));
  }

  private static PlaybackItem item(UUID mediaId, Type type, int position, Integer duration) {
    return new PlaybackItem(
        new Item(UUID.randomUUID(), mediaId, "media", type, position, START), duration);
  }

  private static Window campaignWindow(Campaign campaign) {
    return new Window(campaign.details().startAt(), campaign.details().endAt());
  }
}
