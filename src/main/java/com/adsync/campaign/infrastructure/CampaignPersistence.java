package com.adsync.campaign.infrastructure;

import com.adsync.campaign.application.Campaigns;
import com.adsync.campaign.domain.Campaign;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class CampaignPersistence implements Campaigns {
  private final EntityManager entityManager;

  @Override
  public void create(Campaign campaign) {
    entityManager.persist(new CampaignEntity(campaign));
  }

  @Override
  public boolean lockOwned(UUID campaignId, UUID ownerUserId) {
    // Khóa chiến dịch để các lần thay danh sách thiết bị không ghi xen kẽ.
    return entityManager
            .createQuery(
                "select c from CampaignEntity c where c.id = :id and c.ownerUserId = :owner",
                CampaignEntity.class)
            .setParameter("id", campaignId)
            .setParameter("owner", ownerUserId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getSingleResultOrNull()
        != null;
  }

  @Override
  public void replaceDevices(UUID campaignId, List<UUID> deviceIds, Instant updatedAt) {
    List<CampaignDeviceEntity> current =
        entityManager
            .createQuery(
                "select d from CampaignDeviceEntity d where d.campaignId = :id",
                CampaignDeviceEntity.class)
            .setParameter("id", campaignId)
            .getResultList();
    Set<UUID> currentIds =
        current.stream().map(CampaignDeviceEntity::getDeviceId).collect(Collectors.toSet());
    Set<UUID> requestedIds = Set.copyOf(deviceIds);
    if (currentIds.equals(requestedIds)) {
      return;
    }

    // Giữ lại bản ghi của các thiết bị vẫn nằm trong danh sách.
    current.stream()
        .filter(target -> !requestedIds.contains(target.getDeviceId()))
        .forEach(entityManager::remove);
    requestedIds.stream()
        .filter(id -> !currentIds.contains(id))
        .map(id -> new CampaignDeviceEntity(campaignId, id))
        .forEach(entityManager::persist);
    entityManager.getReference(CampaignEntity.class, campaignId).setUpdatedAt(updatedAt);
  }
}
