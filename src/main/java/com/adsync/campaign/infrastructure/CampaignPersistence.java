package com.adsync.campaign.infrastructure;

import com.adsync.campaign.application.Campaigns;
import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import com.adsync.campaign.infrastructure.JpaCampaigns.DetailRow;
import com.adsync.device.application.DeviceService.AssignmentReleased;
import com.adsync.device.application.PlaybackCampaignTargets;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class CampaignPersistence implements Campaigns, PlaybackCampaignTargets {
  private final EntityManager entityManager;
  private final JpaCampaigns campaigns;

  @Override
  public void create(Campaign campaign) {
    entityManager.persist(new CampaignEntity(campaign));
  }

  @Override
  public Page<Campaign> listForOwner(UUID ownerUserId, Pageable page) {
    return campaigns.findAllByOwnerUserId(ownerUserId, page).map(CampaignEntity::toDomain);
  }

  @Override
  public List<Candidate> findByNormalizedNamesForOwner(
      UUID ownerUserId, List<String> normalizedNames) {
    return campaigns.findNameMatches(ownerUserId, normalizedNames);
  }

  @Override
  public Optional<Detail> findDetailForOwner(UUID campaignId, UUID ownerUserId) {
    // Đọc chiến dịch và thiết bị trong cùng truy vấn để kết quả nhất quán khi có cập nhật.
    List<DetailRow> rows = campaigns.findDetailRows(campaignId, ownerUserId);
    if (rows.isEmpty()) {
      return Optional.empty();
    }
    var deviceIds = rows.stream().map(DetailRow::deviceId).filter(Objects::nonNull).toList();
    return Optional.of(new Detail(rows.getFirst().campaign().toDomain(), deviceIds));
  }

  @Override
  public Optional<Campaign> findOwnedForUpdate(UUID campaignId, UUID ownerUserId) {
    // Khóa cùng một hàng khi cập nhật hoặc thay danh sách thiết bị.
    var campaign =
        entityManager
            .createQuery(
                "select c from CampaignEntity c where c.id = :id and c.ownerUserId = :owner",
                CampaignEntity.class)
            .setParameter("id", campaignId)
            .setParameter("owner", ownerUserId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getSingleResultOrNull();
    return Optional.ofNullable(campaign).map(CampaignEntity::toDomain);
  }

  @Override
  public Optional<Campaign> findOwnedForDeletion(UUID campaignId, UUID ownerUserId) {
    // Khóa FOR UPDATE để chặn lượt phát mới tham chiếu campaign trong lúc dọn lịch.
    return campaigns.lockOwnedForDeletion(campaignId, ownerUserId).map(CampaignEntity::toDomain);
  }

  @Override
  public boolean includes(UUID campaignId, UUID deviceId) {
    return campaigns.lockTargetedCampaign(campaignId, deviceId).isPresent();
  }

  @Override
  public void update(Campaign campaign) {
    entityManager
        .getReference(CampaignEntity.class, campaign.id())
        .updateDetails(campaign.details(), campaign.updatedAt());
  }

  @Override
  public void delete(UUID campaignId) {
    // Khóa ngoại xóa các liên kết thiết bị cùng với chiến dịch.
    entityManager.remove(entityManager.getReference(CampaignEntity.class, campaignId));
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

  @EventListener
  public void removeReleasedDevice(AssignmentReleased event) {
    entityManager
        .createQuery("delete from CampaignDeviceEntity d where d.deviceId = :deviceId")
        .setParameter("deviceId", event.deviceId())
        .executeUpdate();
  }
}
