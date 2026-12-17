package com.adsync.ai.application;

import com.adsync.ai.application.OperationsSummary.HistoryEntry;
import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OperationsSummarySessions {
  void save(CurrentUser owner, OperationsSummary summary);

  List<HistoryEntry> list(CurrentUser owner, int offset, int limit);

  Optional<OperationsSummary> find(CurrentUser owner, UUID id);

  boolean delete(CurrentUser owner, UUID id);
}
