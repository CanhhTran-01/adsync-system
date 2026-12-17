package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.application.DevicePlaybackEventIngestion.Result;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.PlaybackEvent;
import com.adsync.device.domain.PlaybackEvent.ScheduleReference;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DevicePlaybackEventIngestionTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final Instant END = START.plusSeconds(10);
  private final UUID deviceId = UUID.randomUUID();
  private final PlaybackLogs logs = mock(PlaybackLogs.class);
  private final PlaybackScheduleEntries schedules = mock(PlaybackScheduleEntries.class);
  private final PlaybackCampaignTargets campaigns = mock(PlaybackCampaignTargets.class);
  private final MediaDownloads media = mock(MediaDownloads.class);
  private final Devices devices = mock(Devices.class);
  private final DevicePlaybackEventIngestion ingestion =
      new DevicePlaybackEventIngestion(logs, schedules, campaigns, media, devices);

  @BeforeEach
  void currentAssignment() {
    var device = mock(Device.class);
    when(device.assignmentVersion()).thenReturn(2);
    when(devices.find(deviceId)).thenReturn(Optional.of(device));
  }

  @Test
  void writesUniqueEventsInLockOrderAndCountsBothKindsOfDuplicate() {
    var first = event(new UUID(0, 1), "COMPLETED");
    var second = event(new UUID(0, 2), "FAILED");
    var repeated = event(second.eventId(), "COMPLETED");
    when(logs.insertIfAbsent(deviceId, second)).thenReturn(true);

    var result = ingestion.ingest(deviceId, List.of(second, first, repeated));

    assertThat(result).isEqualTo(new Result(1, 2));
    var saved = inOrder(logs);
    saved.verify(logs).insertIfAbsent(deviceId, first);
    saved.verify(logs).insertIfAbsent(deviceId, second);
    saved.verifyNoMoreInteractions();
  }

  @Test
  void rejectsAReversedWindowBeforeWritingAnyEvent() {
    var invalid = new PlaybackEvent(UUID.randomUUID(), null, null, null, END, START, "FAILED", 0);

    assertThatThrownBy(
            () -> ingestion.ingest(deviceId, List.of(event(UUID.randomUUID(), "FAILED"), invalid)))
        .isInstanceOfSatisfying(
            AppException.class,
            exception ->
                assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(logs, schedules, campaigns, media);
  }

  @Test
  void rejectsEventsFromAnAssignmentThatDoesNotExist() {
    var future = new PlaybackEvent(UUID.randomUUID(), null, null, null, START, END, "COMPLETED", 3);

    assertThatThrownBy(() -> ingestion.ingest(deviceId, List.of(future)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(logs);
  }

  @Test
  void fillsOptionalReferencesFromThePublishedEntryForTheAuthenticatedDevice() {
    var entry = new ScheduleReference(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    var event = event(UUID.randomUUID(), "COMPLETED").withReferences(null, null, entry.entryId());
    var saved = event.withReferences(entry.mediaId(), entry.campaignId(), entry.entryId());
    when(schedules.findPublishedEntry(deviceId, entry.entryId())).thenReturn(Optional.of(entry));
    when(logs.insertIfAbsent(deviceId, saved)).thenReturn(true);

    assertThat(ingestion.ingest(deviceId, List.of(event))).isEqualTo(new Result(1, 0));

    verify(logs).insertIfAbsent(deviceId, saved);
    verifyNoInteractions(campaigns, media);
  }

  @Test
  void keepsAnOfflineLogWhenReferencesNoLongerExistOrDoNotBelongToTheDevice() {
    var event =
        event(UUID.randomUUID(), "FAILED")
            .withReferences(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    var saved = event.withReferences(null, null, null);
    when(schedules.findPublishedEntry(deviceId, event.scheduleEntryId()))
        .thenReturn(Optional.empty());
    when(logs.insertIfAbsent(deviceId, saved)).thenReturn(true);

    assertThat(ingestion.ingest(deviceId, List.of(event))).isEqualTo(new Result(1, 0));

    verify(campaigns).includes(event.campaignId(), deviceId);
    verify(logs).insertIfAbsent(deviceId, saved);
  }

  @Test
  void keepsReportedMediaAndAuthorizedCampaignWhenTheyDoNotMatchTheScheduledEntry() {
    var entry = new ScheduleReference(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    var actualMedia = UUID.randomUUID();
    var event =
        event(UUID.randomUUID(), "COMPLETED")
            .withReferences(actualMedia, entry.campaignId(), entry.entryId());
    when(schedules.findPublishedEntry(deviceId, entry.entryId())).thenReturn(Optional.of(entry));
    when(campaigns.includes(entry.campaignId(), deviceId)).thenReturn(true);
    when(media.exists(actualMedia)).thenReturn(true);

    ingestion.ingest(deviceId, List.of(event));

    verify(logs)
        .insertIfAbsent(deviceId, event.withReferences(actualMedia, entry.campaignId(), null));
  }

  private static PlaybackEvent event(UUID id, String result) {
    return new PlaybackEvent(id, null, null, null, START, END, result, 0);
  }
}
