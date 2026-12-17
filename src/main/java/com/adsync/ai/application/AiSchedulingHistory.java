package com.adsync.ai.application;

import com.adsync.ai.application.AiSchedulingSession.Analysis;
import com.adsync.ai.application.AiSchedulingSession.Confirmation;
import com.adsync.ai.application.AiSchedulingSession.Draft;
import com.adsync.ai.application.AiSchedulingSession.HistoryPage;
import com.adsync.ai.application.AiSchedulingSession.Report;
import com.adsync.ai.application.AiSchedulingSession.Window;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.scheduling.application.ScheduleDraftService;
import com.adsync.scheduling.domain.SchedulePlan;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiSchedulingHistory {
  private static final int PAGE_SIZE = 10;
  private final AiSchedulingSessions sessions;
  private final ScheduleDraftService drafts;

  public UUID saveAnalysis(CurrentUser user, Instant startedAt, Analysis analysis) {
    var id = UUID.randomUUID();
    var from = startedAt.truncatedTo(ChronoUnit.MICROS);
    var to = Instant.now().truncatedTo(ChronoUnit.MICROS);
    if (!to.isAfter(from)) {
      to = from.plus(1, ChronoUnit.MICROS);
    }
    sessions.save(
        user, new AiSchedulingSession(id, new Window(from, to), new Report(analysis, null, null)));
    return id;
  }

  public HistoryPage list(CurrentUser user, int page) {
    var entries = sessions.list(user, page * PAGE_SIZE, PAGE_SIZE + 1);
    boolean hasNext = entries.size() > PAGE_SIZE;
    return new HistoryPage(hasNext ? entries.subList(0, PAGE_SIZE) : entries, hasNext);
  }

  public AiSchedulingSession get(CurrentUser user, UUID id) {
    return sessions.find(user, id).orElseThrow(AiSchedulingHistory::missing);
  }

  public void delete(CurrentUser user, UUID id) {
    if (!sessions.delete(user, id)) {
      throw missing();
    }
  }

  @Transactional
  public Report createOrResumeDraft(CurrentUser user, UUID id, Confirmation confirmation) {
    // Khóa phiên để cùng một yêu cầu xác nhận luôn trả về một bản nháp.
    var report = sessions.lock(user, id).orElseThrow(AiSchedulingHistory::missing).report();
    if (report.draft() != null) {
      if (confirmation != null && !report.draft().confirmation().equals(confirmation)) {
        throw new AppException(ErrorCode.AI_SCHEDULING_ALREADY_CONFIRMED);
      }
      return report;
    }
    if (confirmation == null) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    var window = new SchedulePlan.Window(confirmation.startAt(), confirmation.endAt());
    var created = drafts.createDraft(user, confirmation.campaignIds(), window);
    var updated = new Report(report.analysis(), Draft.from(created, confirmation), null);
    sessions.update(user, id, updated);
    return updated;
  }

  @Transactional
  public String saveExplanation(CurrentUser user, UUID id, String text) {
    var report = sessions.lock(user, id).orElseThrow(AiSchedulingHistory::missing).report();
    if (report.draftCommentary() != null) {
      return report.draftCommentary();
    }
    sessions.update(user, id, new Report(report.analysis(), report.draft(), text));
    return text;
  }

  private static AppException missing() {
    return new AppException(ErrorCode.AI_SCHEDULING_SESSION_NOT_FOUND);
  }
}
