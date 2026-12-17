package com.adsync.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.AiOperationsSummaryService.Update;
import com.adsync.ai.application.OperationsSummary.Facts;
import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.ai.application.OperationsSummary.Window;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceOperationsService;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.DeviceStatus;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import com.adsync.device.application.DeviceOperationsService.Snapshot;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

class AiOperationsSummaryServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-17T01:00:00Z");
  private static final Window WINDOW = new Window(NOW.minus(Duration.ofHours(24)), NOW);
  private static final Facts FACTS =
      new Facts(
          new DeviceCounts(2, 1, 1),
          new ScheduleAckCounts(2, 1, 0, 1, 0),
          new PlaybackCounts(4, 3, 2));
  private static final List<DeviceStatus> DEVICES =
      List.of(new DeviceStatus(UUID.randomUUID(), "Màn hình", "SCREEN", true, NOW));
  private final CurrentUser owner =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "User", Role.USER);
  private final DeviceOperationsService devices = mock(DeviceOperationsService.class);
  private final OperationsSummaryCommentary commentary = mock(OperationsSummaryCommentary.class);
  private final OperationsSummarySessions sessions = mock(OperationsSummarySessions.class);
  private final AiOperationsSummaryService service =
      new AiOperationsSummaryService(devices, commentary, sessions);

  @BeforeEach
  void arrangeEvidence() {
    when(devices.summarizeStatus(owner, NOW)).thenReturn(new Snapshot<>(FACTS.devices(), DEVICES));
    when(devices.summarizeScheduleAcks(owner, WINDOW.from(), NOW))
        .thenReturn(new Snapshot<>(FACTS.acknowledgements(), List.of()));
    when(devices.summarizePlayback(owner, WINDOW.from(), NOW))
        .thenReturn(new Snapshot<>(FACTS.playback(), List.of()));
    when(commentary.explain(any(), any(), any())).thenReturn(Flux.just("Đã có", " số liệu."));
  }

  @Test
  void streamsEachStepThenSavesTheSameFactsAndExplanations() {
    var events = service.summarize(owner, "  Kiểm tra ACK  ", NOW);
    verifyNoInteractions(devices, commentary, sessions);
    var received = events.collectList().block(Duration.ofSeconds(5));

    assertThat(received)
        .containsSubsequence(
            new Update.Period(WINDOW),
            new Update.Progress(Step.DEVICES, "started"),
            new Update.Progress(Step.DEVICES, "completed"),
            new Update.Metrics(Step.DEVICES, FACTS.devices(), DEVICES),
            new Update.Token(Step.DEVICES, "Đã có"),
            new Update.Token(Step.DEVICES, " số liệu."),
            new Update.Progress(Step.ACKNOWLEDGEMENTS, "started"),
            new Update.Metrics(Step.ACKNOWLEDGEMENTS, FACTS.acknowledgements(), List.of()),
            new Update.Progress(Step.PLAYBACK, "started"),
            new Update.Metrics(Step.PLAYBACK, FACTS.playback(), List.of()),
            new Update.Progress(Step.SUMMARY, "started"),
            new Update.Token(Step.SUMMARY, "Đã có"),
            new Update.Saving());
    verify(commentary).explain(Step.SUMMARY, FACTS, "Kiểm tra ACK");
    verify(commentary).explain(Step.DEVICES, FACTS.devices(), "Kiểm tra ACK");
    var saved = ArgumentCaptor.forClass(OperationsSummary.class);
    verify(sessions).save(eq(owner), saved.capture());
    assertThat(received).last().isEqualTo(new Update.Saved(saved.getValue().id()));
    assertThat(saved.getValue().window()).isEqualTo(WINDOW);
    assertThat(saved.getValue().report().facts()).isEqualTo(FACTS);
    assertThat(saved.getValue().report().details().devices()).isEqualTo(DEVICES);
    assertThat(saved.getValue().report().explanations()).hasSize(4).containsValue("Đã có số liệu.");
  }

  @Test
  void preservesStreamedFactsWhenModelReturnsNoUsableTextAndDoesNotSave() {
    when(commentary.explain(Step.DEVICES, FACTS.devices(), "")).thenReturn(Flux.just(" "));
    var updates = new ArrayList<Update>();

    assertThatThrownBy(
            () ->
                service
                    .summarize(owner, null, NOW)
                    .doOnNext(updates::add)
                    .blockLast(Duration.ofSeconds(5)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.AI_INVALID_RESPONSE));
    assertThat(updates).contains(new Update.Metrics(Step.DEVICES, FACTS.devices(), DEVICES));
    verifyNoInteractions(sessions);
  }

  @Test
  void emitsSavingButNeverSavedWhenPersistenceFails() {
    doThrow(new IllegalStateException("write failed")).when(sessions).save(eq(owner), any());
    var updates = new ArrayList<Update>();

    assertThatThrownBy(
            () ->
                service
                    .summarize(owner, "", NOW)
                    .doOnNext(updates::add)
                    .blockLast(Duration.ofSeconds(5)))
        .hasMessage("write failed");
    assertThat(updates).last().isEqualTo(new Update.Saving());
  }
}
