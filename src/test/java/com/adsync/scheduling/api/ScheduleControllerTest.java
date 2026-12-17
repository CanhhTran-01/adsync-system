package com.adsync.scheduling.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.api.ScheduleController.OptimizeRequest;
import com.adsync.scheduling.api.ScheduleController.PublishRequest;
import com.adsync.scheduling.api.ScheduleVersionResponse.ScheduledEntry;
import com.adsync.scheduling.api.ScheduleVersionResponse.UnassignedPlayback;
import com.adsync.scheduling.application.ScheduleApprovalService;
import com.adsync.scheduling.application.ScheduleDraftService;
import com.adsync.scheduling.application.ScheduleDraftService.Result;
import com.adsync.scheduling.application.SchedulePublicationService;
import com.adsync.scheduling.application.ScheduleQueryService;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.EntryStatus;
import com.adsync.scheduling.domain.ScheduleVersion.Publication;
import com.adsync.scheduling.domain.ScheduleVersion.Publication.Delivery;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import jakarta.validation.Validation;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

class ScheduleControllerTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final Instant END = START.plusSeconds(60);
  private static final Window WINDOW = new Window(START, END);

  private final ScheduleDraftService drafts = mock(ScheduleDraftService.class);
  private final ScheduleQueryService schedules = mock(ScheduleQueryService.class);
  private final ScheduleApprovalService approvals = mock(ScheduleApprovalService.class);
  private final SchedulePublicationService publications = mock(SchedulePublicationService.class);
  private final ScheduleController controller =
      new ScheduleController(drafts, schedules, approvals, publications);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "operator@example.test", "Operator", Role.USER);
  private final UUID campaignId = UUID.randomUUID();
  private final UUID deviceId = UUID.randomUUID();
  private final UUID playlistId = UUID.randomUUID();

  @Test
  void returnsTheSavedDraftWithAssignedAndUnassignedPlaybacks() {
    var entry =
        new Entry(
            UUID.randomUUID(),
            deviceId,
            campaignId,
            playlistId,
            UUID.randomUUID(),
            START,
            START.plusSeconds(10),
            EntryStatus.PLANNED);
    var unassigned =
        new Playback(
            campaignId, playlistId, UUID.randomUUID(), UUID.randomUUID(), deviceId, WINDOW, 90, 1);
    var version =
        new ScheduleVersion(
            UUID.randomUUID(), 3, Status.DRAFT, "0hard/-1soft", user.id(), START, null, null);
    when(drafts.createDraft(user, List.of(campaignId), WINDOW))
        .thenReturn(new Result(new Detail(version, List.of(entry)), List.of(unassigned)));

    var response = controller.optimize(user, new OptimizeRequest(List.of(campaignId), START, END));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getBody())
        .isEqualTo(
            new ScheduleVersionResponse(
                version.id(),
                3,
                Status.DRAFT,
                "0hard/-1soft",
                user.id(),
                START,
                null,
                null,
                List.of(
                    new ScheduledEntry(
                        entry.id(),
                        deviceId,
                        campaignId,
                        playlistId,
                        entry.mediaId(),
                        START,
                        START.plusSeconds(10),
                        EntryStatus.PLANNED,
                        false)),
                List.of(
                    new UnassignedPlayback(
                        deviceId,
                        campaignId,
                        playlistId,
                        unassigned.playlistItemId(),
                        unassigned.mediaId(),
                        90))));
    verify(drafts).createDraft(user, List.of(campaignId), WINDOW);
  }

  @Test
  void readsTheSavedVersionAndItsEntriesForTheAuthenticatedUser() {
    var version =
        new ScheduleVersion(
            UUID.randomUUID(), 4, Status.PUBLISHED, null, user.id(), START, START, END);
    var entry =
        new Entry(
            UUID.randomUUID(),
            deviceId,
            campaignId,
            playlistId,
            UUID.randomUUID(),
            START,
            START.plusSeconds(10),
            EntryStatus.PLANNED);
    when(schedules.get(user, version.id())).thenReturn(new Detail(version, List.of(entry)));

    var response = controller.get(user, version.id());

    assertThat(response)
        .isEqualTo(
            new ScheduleVersionResponse(
                version.id(),
                4,
                Status.PUBLISHED,
                null,
                user.id(),
                START,
                START,
                END,
                List.of(
                    new ScheduledEntry(
                        entry.id(),
                        deviceId,
                        campaignId,
                        playlistId,
                        entry.mediaId(),
                        entry.startAt(),
                        entry.endAt(),
                        EntryStatus.PLANNED,
                        false)),
                null));
    verifyNoInteractions(drafts);
  }

  @Test
  void identifiesParallelEntriesInTheNewDraftAndInTheStoredVersion() {
    var version =
        new ScheduleVersion(
            UUID.randomUUID(), 4, Status.DRAFT, "0hard/0soft", user.id(), START, null, null);
    UUID otherDevice = UUID.randomUUID();
    UUID otherCampaign = UUID.randomUUID();
    UUID otherPlaylist = UUID.randomUUID();
    var first = entry(deviceId, campaignId, playlistId, 0, 10);
    var second = entry(deviceId, campaignId, playlistId, 10, 20);
    var after = entry(deviceId, campaignId, playlistId, 20, 30);
    var parallel = entry(otherDevice, otherCampaign, otherPlaylist, 0, 20);
    var detail = new Detail(version, List.of(first, parallel, second, after));
    var campaigns = List.of(campaignId, otherCampaign);
    when(drafts.createDraft(user, campaigns, WINDOW)).thenReturn(new Result(detail, List.of()));
    when(schedules.get(user, version.id())).thenReturn(detail);

    var draft = controller.optimize(user, new OptimizeRequest(campaigns, START, END)).getBody();
    var stored = controller.get(user, version.id());

    assertThat(draft.entries()).isEqualTo(stored.entries());
    assertThat(stored.entries())
        .extracting(ScheduledEntry::overlapsOtherDevice)
        .containsExactly(true, true, true, false);
  }

  @Test
  void returnsTheSavedApprovalForTheAuthenticatedOwner() {
    UUID versionId = UUID.randomUUID();
    var version =
        new ScheduleVersion(
            versionId, 3, Status.APPROVED, "0hard/0soft", user.id(), START, END, null);
    when(approvals.approve(user, versionId)).thenReturn(version);

    assertThat(controller.approve(user, versionId))
        .isEqualTo(new ScheduleController.ApprovalResponse(versionId, Status.APPROVED, END));
    verifyNoInteractions(drafts, schedules);
  }

  @Test
  void returnsPublicationTimeAndCommandIdsForTheAuthenticatedOwner() {
    UUID versionId = UUID.randomUUID();
    UUID commandId = UUID.randomUUID();
    var published =
        new ScheduleVersion(versionId, 3, Status.PUBLISHED, null, user.id(), START, START, END);
    when(publications.publish(user, versionId, true))
        .thenReturn(new Publication(published, List.of(new Delivery(deviceId, commandId))));

    assertThat(controller.publish(user, versionId, new PublishRequest(true)))
        .isEqualTo(
            new SchedulePublicationResponse(
                versionId,
                Status.PUBLISHED,
                END,
                List.of(new SchedulePublicationResponse.Command(deviceId, commandId))));
    verifyNoInteractions(drafts, approvals, schedules);
  }

  @Test
  void requiresAnExplicitTrueConfirmation() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();

      assertThat(validator.validate(new PublishRequest(null))).hasSize(1);
      assertThat(validator.validate(new PublishRequest(false))).hasSize(1);
      assertThat(validator.validate(new PublishRequest(true))).isEmpty();
    }
  }

  @Test
  void listsScheduleVersionsWithNewestFirstSortingAndPaginationMetadata() {
    var first =
        new ScheduleVersion(
            UUID.randomUUID(), 4, Status.DRAFT, "0hard/0soft", user.id(), START, null, null);
    var second =
        new ScheduleVersion(
            UUID.randomUUID(), 3, Status.PUBLISHED, null, user.id(), START, START, END);
    var page = PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    when(schedules.list(user, page)).thenReturn(new PageImpl<>(List.of(first, second), page, 5));

    assertThat(controller.list(user, 1, 2))
        .isEqualTo(
            new SchedulePageResponse(
                List.of(
                    new SchedulePageResponse.Item(
                        first.id(), 4, Status.DRAFT, "0hard/0soft", user.id(), START),
                    new SchedulePageResponse.Item(
                        second.id(), 3, Status.PUBLISHED, null, user.id(), START)),
                1,
                2,
                5,
                3));
    verifyNoInteractions(drafts);
  }

  @Test
  void returnsAnEmptyPageAndKeepsTheOwnerTotalsWhenPastTheLastPage() {
    var page = PageRequest.of(9, 20, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    when(schedules.list(user, page)).thenReturn(new PageImpl<>(List.of(), page, 2));

    assertThat(controller.list(user, 9, 20))
        .isEqualTo(new SchedulePageResponse(List.of(), 9, 20, 2, 1));
  }

  @Test
  void requiresCampaignIdsAndBothTimeBounds() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();

      assertThat(validator.validate(new OptimizeRequest(null, null, null)))
          .extracting(violation -> violation.getPropertyPath().toString())
          .containsExactlyInAnyOrder("campaignIds", "startAt", "endAt");
      assertThat(validator.validate(new OptimizeRequest(List.of(), START, END))).hasSize(1);
      assertThat(
              validator.validate(new OptimizeRequest(Collections.singletonList(null), START, END)))
          .hasSize(1);
      assertThat(validator.validate(new OptimizeRequest(List.of(campaignId), START, END)))
          .isEmpty();
    }
  }

  @Test
  void forwardsTheOwnershipErrorToTheApiExceptionHandler() {
    var error = new AppException(ErrorCode.CAMPAIGN_NOT_FOUND);
    when(drafts.createDraft(user, List.of(campaignId), WINDOW)).thenThrow(error);

    assertThatThrownBy(
            () -> controller.optimize(user, new OptimizeRequest(List.of(campaignId), START, END)))
        .isSameAs(error);
  }

  private static Entry entry(UUID device, UUID campaign, UUID playlist, int from, int to) {
    return new Entry(
        UUID.randomUUID(),
        device,
        campaign,
        playlist,
        UUID.randomUUID(),
        START.plusSeconds(from),
        START.plusSeconds(to),
        EntryStatus.PLANNED);
  }
}
