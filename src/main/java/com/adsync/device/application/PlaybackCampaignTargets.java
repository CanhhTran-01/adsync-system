package com.adsync.device.application;

import java.util.UUID;

public interface PlaybackCampaignTargets {
  boolean includes(UUID campaignId, UUID deviceId);
}
