package com.adsync.ai.application;

import com.adsync.ai.application.CampaignReconciliation.HistoryPage;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CampaignReconciliationHistory {
  private static final int PAGE_SIZE = 10;
  private final CampaignReconciliationSessions sessions;

  public HistoryPage list(CurrentUser user, int page) {
    var entries = sessions.list(user, page * PAGE_SIZE, PAGE_SIZE + 1);
    boolean hasNext = entries.size() > PAGE_SIZE;
    return new HistoryPage(hasNext ? entries.subList(0, PAGE_SIZE) : entries, hasNext);
  }

  public CampaignReconciliation get(CurrentUser user, UUID id) {
    return sessions
        .find(user, id)
        .orElseThrow(() -> new AppException(ErrorCode.AI_RECONCILIATION_SESSION_NOT_FOUND));
  }

  public void delete(CurrentUser user, UUID id) {
    if (!sessions.delete(user, id)) {
      throw new AppException(ErrorCode.AI_RECONCILIATION_SESSION_NOT_FOUND);
    }
  }
}
