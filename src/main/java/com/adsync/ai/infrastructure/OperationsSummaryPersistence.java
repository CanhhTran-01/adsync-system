package com.adsync.ai.infrastructure;

import static com.adsync.ai.infrastructure.AiReportPersistence.Type.OPERATIONS_SUMMARY;

import com.adsync.ai.application.OperationsSummary;
import com.adsync.ai.application.OperationsSummary.HistoryEntry;
import com.adsync.ai.application.OperationsSummary.Report;
import com.adsync.ai.application.OperationsSummary.Window;
import com.adsync.ai.application.OperationsSummarySessions;
import com.adsync.ai.infrastructure.AiReportPersistence.Header;
import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class OperationsSummaryPersistence implements OperationsSummarySessions {
  private final AiReportPersistence reports;

  @Override
  public void save(CurrentUser owner, OperationsSummary summary) {
    var header = new Header(summary.id(), summary.window().from(), summary.window().to(), null);
    reports.save(owner, OPERATIONS_SUMMARY, header, summary.report());
  }

  @Override
  public List<HistoryEntry> list(CurrentUser owner, int offset, int limit) {
    return reports.list(owner, OPERATIONS_SUMMARY, offset, limit).stream()
        .map(header -> new HistoryEntry(header.id(), window(header)))
        .toList();
  }

  @Override
  public Optional<OperationsSummary> find(CurrentUser owner, UUID id) {
    return reports
        .find(owner, OPERATIONS_SUMMARY, id, Report.class)
        .map(saved -> new OperationsSummary(id, window(saved.header()), saved.report()));
  }

  @Override
  public boolean delete(CurrentUser owner, UUID id) {
    return reports.delete(owner, OPERATIONS_SUMMARY, id);
  }

  private static Window window(Header header) {
    return new Window(header.from(), header.to());
  }
}
