package com.adsync.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.campaign.domain.Campaign;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist;
import com.adsync.device.application.DeviceSchedulePublisher;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.Command.Reference;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.application.ScheduleInputService.Input;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.EntryStatus;
import com.adsync.scheduling.domain.ScheduleVersion.Publication.Delivery;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class SchedulePublicationServiceTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final Instant END = START.plusSeconds(60);

  private final ScheduleLifecycle lifecycle = mock(ScheduleLifecycle.class);
  private final ScheduleQueries schedules = mock(ScheduleQueries.class);
  private final ScheduleInputService inputs = mock(ScheduleInputService.class);
  private final DeviceSchedulePublisher devices = mock(DeviceSchedulePublisher.class);
  private final SchedulePublicationService service =
      new SchedulePublicationService(lifecycle, schedules, inputs, devices);
  private final CurrentUser owner =
      new CurrentUser(UUID.randomUUID(), "owner@example.test", "Owner", Role.USER);
  private final UUID versionId = UUID.randomUUID();
  private final UUID campaignId = UUID.randomUUID();
  private final UUID playlistId = UUID.randomUUID();
  private final UUID mediaId = UUID.randomUUID();
  private final UUID firstDevice = new UUID(0, 1);
  private final UUID secondDevice = new UUID(0, 2);
  private final ScheduleVersion approved =
      new ScheduleVersion(versionId, 3, Status.APPROVED, null, owner.id(), START, START, null);
  private final Playlist.PlaybackItem media =
      new Playlist.PlaybackItem(
          new Playlist.Item(UUID.randomUUID(), mediaId, "demo.png", Type.IMAGE, 1, START), null);

  @Test
  void queuesOneCommandPerDeviceInEntryOrderBeforeMarkingTheVersionPublished() {
    var first = entry(firstDevice, START);
    var otherDevice = entry(secondDevice, START);
    var next = entry(firstDevice, first.endAt());
    prepareApproved(List.of(first, otherDevice, next));
    when(inputs.load(owner, campaignId))
        .thenReturn(input(List.of(firstDevice, secondDevice), START, List.of(media)));
    var firstSchedule = new PublishSchedule(versionId, List.of(payload(first), payload(next)));
    var secondSchedule = new PublishSchedule(versionId, List.of(payload(otherDevice)));
    var firstCommand = new Reference(firstDevice, UUID.randomUUID());
    var secondCommand = new Reference(secondDevice, UUID.randomUUID());
    when(devices.enqueue(owner, firstDevice, firstSchedule))
        .thenReturn(command(firstCommand, firstSchedule));
    when(devices.enqueue(owner, secondDevice, secondSchedule))
        .thenReturn(command(secondCommand, secondSchedule));

    var result = service.publish(owner, versionId, true);

    assertThat(result.version().status()).isEqualTo(Status.PUBLISHED);
    assertThat(result.version().approvedAt()).isEqualTo(approved.approvedAt());
    assertThat(result.version().publishedAt()).isNotNull();
    assertThat(result.commands())
        .containsExactly(
            new Delivery(firstDevice, firstCommand.commandId()),
            new Delivery(secondDevice, secondCommand.commandId()));
    var inOrder = inOrder(lifecycle, schedules, inputs, devices);
    inOrder.verify(lifecycle).findOwnedForUpdate(versionId, owner.id());
    inOrder.verify(schedules).findOwnedDetail(versionId, owner.id());
    inOrder.verify(devices).lockTargets(owner, List.of(firstDevice, secondDevice, firstDevice));
    inOrder.verify(inputs).load(owner, campaignId);
    inOrder.verify(devices).enqueue(owner, firstDevice, firstSchedule);
    inOrder.verify(devices).enqueue(owner, secondDevice, secondSchedule);
    inOrder.verify(lifecycle).save(result.version());
  }

  @Test
  void reusesTheOriginalPublicationAndCommandIdsOnRetry() {
    var published = approved.published(START.plusSeconds(5));
    var first = new Reference(firstDevice, UUID.randomUUID());
    var second = new Reference(secondDevice, UUID.randomUUID());
    when(lifecycle.findOwnedForUpdate(versionId, owner.id())).thenReturn(Optional.of(published));
    when(devices.findPublications(versionId)).thenReturn(List.of(second, first));

    var result = service.publish(owner, versionId, true);

    assertThat(result.version()).isEqualTo(published);
    assertThat(result.commands())
        .containsExactly(
            new Delivery(firstDevice, first.commandId()),
            new Delivery(secondDevice, second.commandId()));
    verify(devices, never()).enqueue(any(), any(), any());
    verify(lifecycle, never()).save(any());
    verifyNoInteractions(schedules, inputs);
  }

  @Test
  void refusesPublicationWithoutConfirmationOrTheUserRole() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    expectError(() -> service.publish(admin, versionId, true), ErrorCode.FORBIDDEN);
    expectError(() -> service.publish(owner, versionId, false), ErrorCode.VALIDATION_ERROR);
    expectError(() -> service.publish(owner, versionId, null), ErrorCode.VALIDATION_ERROR);
    verifyNoInteractions(lifecycle, schedules, inputs, devices);
  }

  @Test
  void hidesVersionsOwnedByAnotherAccount() {
    when(lifecycle.findOwnedForUpdate(versionId, owner.id())).thenReturn(Optional.empty());

    expectError(() -> service.publish(owner, versionId, true), ErrorCode.SCHEDULE_NOT_FOUND);

    verifyNoInteractions(schedules, inputs, devices);
  }

  @ParameterizedTest
  @EnumSource(
      value = Status.class,
      names = {"DRAFT", "SUPERSEDED"})
  void onlyPublishesAnApprovedVersion(Status status) {
    when(lifecycle.findOwnedForUpdate(versionId, owner.id()))
        .thenReturn(
            Optional.of(
                new ScheduleVersion(versionId, 3, status, null, owner.id(), START, null, null)));

    expectError(() -> service.publish(owner, versionId, true), ErrorCode.SCHEDULE_NOT_APPROVED);

    verifyNoInteractions(schedules, inputs, devices);
  }

  @Test
  void refusesPublicationOfAnEmptyVersion() {
    prepareApproved(List.of());

    expectError(() -> service.publish(owner, versionId, true), ErrorCode.SCHEDULE_EMPTY);

    verify(lifecycle, never()).save(any());
    verifyNoInteractions(inputs, devices);
  }

  @Test
  void rejectsEntriesWhenATargetWasRemovedOrTheCampaignWindowNoLongerFits() {
    prepareApproved(List.of(entry(firstDevice, START)));
    when(inputs.load(owner, campaignId))
        .thenReturn(
            input(List.of(secondDevice), START, List.of(media)),
            input(List.of(firstDevice), START.plusSeconds(1), List.of(media)));

    expectError(() -> service.publish(owner, versionId, true), ErrorCode.SCHEDULE_INPUT_CHANGED);
    expectError(() -> service.publish(owner, versionId, true), ErrorCode.SCHEDULE_INPUT_CHANGED);

    verify(lifecycle, never()).save(any());
    verify(devices, never()).enqueue(any(), any(), any());
  }

  @Test
  void rejectsPlaylistMediaThatWasRemoved() {
    prepareApproved(List.of(entry(firstDevice, START)));
    when(inputs.load(owner, campaignId)).thenReturn(input(List.of(firstDevice), START, List.of()));

    expectError(() -> service.publish(owner, versionId, true), ErrorCode.SCHEDULE_INPUT_CHANGED);

    verify(lifecycle, never()).save(any());
    verify(devices, never()).enqueue(any(), any(), any());
  }

  private void prepareApproved(List<Entry> entries) {
    when(lifecycle.findOwnedForUpdate(versionId, owner.id())).thenReturn(Optional.of(approved));
    when(schedules.findOwnedDetail(versionId, owner.id()))
        .thenReturn(Optional.of(new Detail(approved, entries)));
  }

  private Input input(List<UUID> targets, Instant start, List<Playlist.PlaybackItem> items) {
    var details = new Campaign.Details(playlistId, "Demo", null, start, END, 1, null);
    return new Input(
        new Campaign(campaignId, owner.id(), details, Campaign.Status.DRAFT, START, START),
        targets,
        items);
  }

  private Entry entry(UUID device, Instant time) {
    return new Entry(
        UUID.randomUUID(),
        device,
        campaignId,
        playlistId,
        mediaId,
        time,
        time.plusSeconds(10),
        EntryStatus.PLANNED);
  }

  private static PublishSchedule.Entry payload(Entry entry) {
    return new PublishSchedule.Entry(
        entry.id(), entry.mediaId(), entry.campaignId(), entry.startAt(), entry.endAt());
  }

  private static Command command(Reference reference, PublishSchedule payload) {
    return new Command(
        reference.commandId(),
        reference.deviceId(),
        payload,
        CommandStatus.PENDING,
        0,
        END,
        null,
        null,
        START,
        null,
        0);
  }

  private static void expectError(Runnable action, ErrorCode code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            AppException.class, exception -> assertThat(exception.getErrorCode()).isEqualTo(code));
  }
}
