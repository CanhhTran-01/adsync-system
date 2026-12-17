package com.adsync.ai.application;

import com.adsync.ai.application.CampaignReconciliation.Entry;
import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CampaignReconciliationSessions {
  void save(CurrentUser owner, CampaignReconciliation summary);

  List<Entry> list(CurrentUser owner, int offset, int limit);

  Optional<CampaignReconciliation> find(CurrentUser owner, UUID id);

  boolean delete(CurrentUser owner, UUID id);
}
