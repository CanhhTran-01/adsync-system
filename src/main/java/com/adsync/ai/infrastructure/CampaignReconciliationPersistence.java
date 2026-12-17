package com.adsync.ai.infrastructure;

import static com.adsync.ai.infrastructure.AiReportPersistence.Type.CAMPAIGN_RECONCILIATION;

import com.adsync.ai.application.CampaignReconciliation;
import com.adsync.ai.application.CampaignReconciliation.Entry;
import com.adsync.ai.application.CampaignReconciliation.Report;
import com.adsync.ai.application.CampaignReconciliation.Window;
import com.adsync.ai.application.CampaignReconciliationSessions;
import com.adsync.ai.infrastructure.AiReportPersistence.Header;
import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class CampaignReconciliationPersistence implements CampaignReconciliationSessions {
  private final AiReportPersistence reports;

  @Override
  public void save(CurrentUser owner, CampaignReconciliation summary) {
    var header =
        new Header(
            summary.id(),
            summary.window().from(),
            summary.window().to(),
            summary.report().facts().target().name());
    reports.save(owner, CAMPAIGN_RECONCILIATION, header, summary.report());
  }

  @Override
  public List<Entry> list(CurrentUser owner, int offset, int limit) {
    return reports.list(owner, CAMPAIGN_RECONCILIATION, offset, limit).stream()
        .map(header -> new Entry(header.id(), header.title(), window(header)))
        .toList();
  }

  @Override
  public Optional<CampaignReconciliation> find(CurrentUser owner, UUID id) {
    return reports
        .find(owner, CAMPAIGN_RECONCILIATION, id, Report.class)
        .map(saved -> new CampaignReconciliation(id, window(saved.header()), saved.report()));
  }

  @Override
  public boolean delete(CurrentUser owner, UUID id) {
    return reports.delete(owner, CAMPAIGN_RECONCILIATION, id);
  }

  private static Window window(Header header) {
    return new Window(header.from(), header.to());
  }
}
