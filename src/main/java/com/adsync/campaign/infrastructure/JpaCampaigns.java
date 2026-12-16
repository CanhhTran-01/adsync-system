package com.adsync.campaign.infrastructure;

import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaCampaigns extends JpaRepository<CampaignEntity, UUID> {
  Page<CampaignEntity> findAllByOwnerUserId(UUID ownerUserId, Pageable page);

  @Query(
      """
      select new com.adsync.campaign.domain.Campaign$NameMatch$Candidate(c.id, c.name, c.startAt, c.endAt)
      from CampaignEntity c
      where c.ownerUserId = :ownerUserId and lower(c.name) in :normalizedNames
      order by c.startAt, c.id
      """)
  List<Candidate> findNameMatches(
      @Param("ownerUserId") UUID ownerUserId,
      @Param("normalizedNames") List<String> normalizedNames);

  @Query(
      """
      select new com.adsync.campaign.infrastructure.JpaCampaigns$DetailRow(c, d.deviceId)
      from CampaignEntity c
      left join CampaignDeviceEntity d on d.campaignId = c.id
      where c.id = :campaignId and c.ownerUserId = :ownerUserId
      order by d.deviceId
      """)
  List<DetailRow> findDetailRows(
      @Param("campaignId") UUID campaignId, @Param("ownerUserId") UUID ownerUserId);

  @Query(
      value =
          """
          SELECT c.*
          FROM campaigns c
          WHERE c.id = :campaignId AND c.owner_user_id = :ownerUserId
          FOR UPDATE OF c
          """,
      nativeQuery = true)
  Optional<CampaignEntity> lockOwnedForDeletion(
      @Param("campaignId") UUID campaignId, @Param("ownerUserId") UUID ownerUserId);

  @Query(
      value =
          """
          select c.id
          from campaigns c
          join campaign_devices t on t.campaign_id = c.id
          where c.id = :campaignId and t.device_id = :deviceId
          for key share of c
          """,
      nativeQuery = true)
  Optional<UUID> lockTargetedCampaign(UUID campaignId, UUID deviceId);

  record DetailRow(CampaignEntity campaign, UUID deviceId) {}
}
