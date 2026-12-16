package com.adsync.campaign.application;

import java.util.UUID;

public interface CampaignScheduleCleanup {
  void removeDraftReferences(UUID campaignId);
}
