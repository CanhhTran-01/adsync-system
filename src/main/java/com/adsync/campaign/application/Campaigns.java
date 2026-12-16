package com.adsync.campaign.application;

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface Campaigns {
  void create(Campaign campaign);

  Page<Campaign> listForOwner(UUID ownerUserId, Pageable page);

  List<Candidate> findByNormalizedNamesForOwner(UUID ownerUserId, List<String> normalizedNames);

  Optional<Detail> findDetailForOwner(UUID campaignId, UUID ownerUserId);

  Optional<Campaign> findOwnedForUpdate(UUID campaignId, UUID ownerUserId);

  Optional<Campaign> findOwnedForDeletion(UUID campaignId, UUID ownerUserId);

  void update(Campaign campaign);

  void delete(UUID campaignId);

  void replaceDevices(UUID campaignId, List<UUID> deviceIds, Instant updatedAt);
}
