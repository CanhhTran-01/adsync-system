package com.adsync.scheduling.infrastructure;

import com.adsync.campaign.application.CampaignScheduleCleanup;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class ScheduleCampaignCleanup implements CampaignScheduleCleanup {
  private final JpaScheduleVersions versions;
  private final EntityManager entityManager;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void removeDraftReferences(UUID campaignId) {
    List<ScheduleVersionEntity> affected = versions.lockReferencingCampaign(campaignId);
    if (affected.isEmpty()) {
      return;
    }
    if (affected.stream().anyMatch(version -> version.getStatus() != Status.DRAFT)) {
      throw new AppException(ErrorCode.CAMPAIGN_HAS_SCHEDULE_HISTORY);
    }

    List<UUID> versionIds = affected.stream().map(ScheduleVersionEntity::getId).toList();
    deleteEntries(campaignId, versionIds);

    // Lịch nháp còn lượt của campaign khác phải bỏ điểm cũ sau khi thay đổi nội dung.
    Set<UUID> remaining = versionsWithEntries(versionIds);
    for (ScheduleVersionEntity version : affected) {
      if (remaining.contains(version.getId())) {
        version.clearSolverScore();
      } else {
        entityManager.remove(version);
      }
    }
  }

  private void deleteEntries(UUID campaignId, List<UUID> versionIds) {
    entityManager
        .createQuery(
            """
            delete from ScheduleEntryEntity e
            where e.campaignId = :campaignId and e.scheduleVersion.id in :versionIds
            """)
        .setParameter("campaignId", campaignId)
        .setParameter("versionIds", versionIds)
        .executeUpdate();
  }

  private Set<UUID> versionsWithEntries(List<UUID> versionIds) {
    return Set.copyOf(
        entityManager
            .createQuery(
                """
                select distinct e.scheduleVersion.id from ScheduleEntryEntity e
                where e.scheduleVersion.id in :versionIds
                """,
                UUID.class)
            .setParameter("versionIds", versionIds)
            .getResultList());
  }
}
