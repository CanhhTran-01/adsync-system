package com.adsync.campaign.application;

import com.adsync.campaign.domain.Campaign;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface Campaigns {
  void create(Campaign campaign);

  boolean lockOwned(UUID campaignId, UUID ownerUserId);

  void replaceDevices(UUID campaignId, List<UUID> deviceIds, Instant updatedAt);
}
