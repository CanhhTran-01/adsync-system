package com.adsync.campaign.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.assertArg;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CampaignPersistenceTest {
  private static final Instant UPDATED_AT = Instant.parse("2026-12-15T10:00:00Z");

  @Mock private EntityManager entityManager;
  @Mock private TypedQuery<CampaignDeviceEntity> deviceQuery;

  private final UUID campaignId = UUID.randomUUID();
  private final CampaignDeviceEntity retained =
      new CampaignDeviceEntity(campaignId, UUID.randomUUID());
  private final CampaignDeviceEntity removed =
      new CampaignDeviceEntity(campaignId, UUID.randomUUID());

  @Test
  void replacesOnlyChangedTargetsAndUpdatesTheCampaignTimestamp(@Mock CampaignEntity campaign) {
    var persistence = new CampaignPersistence(entityManager);
    UUID added = UUID.randomUUID();
    givenCurrentTargets();
    when(entityManager.getReference(CampaignEntity.class, campaignId)).thenReturn(campaign);

    persistence.replaceDevices(campaignId, List.of(retained.getDeviceId(), added), UPDATED_AT);

    verify(entityManager).remove(removed);
    verify(entityManager, never()).remove(retained);
    verify(entityManager)
        .persist(
            assertArg(
                target ->
                    assertThat(((CampaignDeviceEntity) target).getDeviceId()).isEqualTo(added)));
    verify(campaign).setUpdatedAt(UPDATED_AT);
  }

  @Test
  void retryingWithTheSameTargetsDoesNotChangeRowsOrTimestamp() {
    var persistence = new CampaignPersistence(entityManager);
    givenCurrentTargets();

    persistence.replaceDevices(
        campaignId, List.of(removed.getDeviceId(), retained.getDeviceId()), UPDATED_AT);

    verify(entityManager, never()).persist(any());
    verify(entityManager, never()).remove(any());
    verify(entityManager, never()).getReference(eq(CampaignEntity.class), eq(campaignId));
  }

  private void givenCurrentTargets() {
    when(entityManager.createQuery(any(String.class), eq(CampaignDeviceEntity.class)))
        .thenReturn(deviceQuery);
    when(deviceQuery.setParameter("id", campaignId)).thenReturn(deviceQuery);
    when(deviceQuery.getResultList()).thenReturn(List.of(retained, removed));
  }
}
