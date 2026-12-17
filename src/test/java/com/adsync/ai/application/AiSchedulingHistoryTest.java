package com.adsync.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.ai.application.AiSchedulingSession.Analysis;
import com.adsync.ai.application.AiSchedulingSession.Confirmation;
import com.adsync.ai.application.AiSchedulingSession.Draft;
import com.adsync.ai.application.AiSchedulingSession.Report;
import com.adsync.ai.application.AiSchedulingSession.Window;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.application.ScheduleDraftService;
import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.ScheduleVersion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AiSchedulingHistoryTest {
  private final Instant start = Instant.parse("2026-12-18T01:00:00Z");
  private final Instant end = start.plusSeconds(3600);
  private final UUID id = UUID.randomUUID();
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Demo", Role.USER);
  private final Confirmation confirmation =
      new Confirmation(List.of(UUID.randomUUID()), start, end);
  private final Analysis analysis =
      new Analysis(
          "Lập lịch cho chiến dịch", new Preview(List.of(), start, end), "Chiến dịch", "Khung giờ");
  private final AiSchedulingSessions sessions = mock(AiSchedulingSessions.class);
  private final ScheduleDraftService drafts = mock(ScheduleDraftService.class);
  private final AiSchedulingHistory history = new AiSchedulingHistory(sessions, drafts);

  @Test
  void linksTheCreatedDraftToTheSameSession() {
    load(new Report(analysis, null, null));
    var version =
        new ScheduleVersion(
            UUID.randomUUID(),
            4,
            ScheduleVersion.Status.DRAFT,
            "0hard/0soft",
            user.id(),
            start,
            null,
            null);
    when(drafts.createDraft(user, confirmation.campaignIds(), new SchedulePlan.Window(start, end)))
        .thenReturn(
            new ScheduleDraftService.Result(
                new ScheduleVersion.Detail(version, List.of()), List.of()));

    var result = history.createOrResumeDraft(user, id, confirmation);

    assertThat(result.draft().scheduleVersionId()).isEqualTo(version.id());
    assertThat(result.draft().confirmation()).isEqualTo(confirmation);
    assertThat(result.analysis()).isEqualTo(analysis);
    verify(sessions).update(user, id, result);
  }

  @Test
  void resumesTheExistingDraftWithoutCreatingAnotherAndRejectsDifferentInputs() {
    var report = new Report(analysis, draft(), null);
    load(report);

    assertThat(history.createOrResumeDraft(user, id, confirmation)).isEqualTo(report);
    assertThat(history.createOrResumeDraft(user, id, null)).isEqualTo(report);
    assertThatThrownBy(
            () ->
                history.createOrResumeDraft(
                    user,
                    id,
                    new Confirmation(confirmation.campaignIds(), start, end.plusSeconds(60))))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.AI_SCHEDULING_ALREADY_CONFIRMED));
    verifyNoInteractions(drafts);
  }

  @Test
  void recordsTheExplanationOnTheExistingDraftAndKeepsTheFirstCompletedResult() {
    var draft = draft();
    load(new Report(analysis, draft, null));

    assertThat(history.saveExplanation(user, id, "Đã tạo bản nháp")).isEqualTo("Đã tạo bản nháp");
    var saved = new Report(analysis, draft, "Đã tạo bản nháp");
    verify(sessions).update(user, id, saved);

    load(saved);
    assertThat(history.saveExplanation(user, id, "Phản hồi từ lần chạy khác"))
        .isEqualTo("Đã tạo bản nháp");
  }

  private void load(Report report) {
    when(sessions.lock(user, id))
        .thenReturn(Optional.of(new AiSchedulingSession(id, new Window(start, end), report)));
  }

  private Draft draft() {
    return new Draft(UUID.randomUUID(), 4, 0, "0hard/0soft", List.of(), confirmation);
  }
}
