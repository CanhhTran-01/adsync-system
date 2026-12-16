package com.adsync.campaign.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.assertArg;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.campaign.infrastructure.JpaCampaigns.DetailRow;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class CampaignPersistenceTest {
  private static final Instant UPDATED_AT = Instant.parse("2026-12-15T10:00:00Z");

  @Mock private EntityManager entityManager;
  @Mock private JpaCampaigns campaigns;
  @Mock private TypedQuery<CampaignDeviceEntity> deviceQuery;

  private final UUID campaignId = UUID.randomUUID();
  private final CampaignDeviceEntity retained =
      new CampaignDeviceEntity(campaignId, UUID.randomUUID());
  private final CampaignDeviceEntity removed =
      new CampaignDeviceEntity(campaignId, UUID.randomUUID());

  @Test
  void mapsTheOwnerFilteredPageToCampaigns() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var campaign = sampleCampaign();
    var page = PageRequest.of(0, 1);
    when(campaigns.findAllByOwnerUserId(campaign.ownerUserId(), page))
        .thenReturn(new PageImpl<>(List.of(new CampaignEntity(campaign)), page, 4));

    var result = persistence.listForOwner(campaign.ownerUserId(), page);

    assertThat(result.getContent()).containsExactly(campaign);
    assertThat(result.getTotalElements()).isEqualTo(4);
  }

  @Test
  void passesTheOwnerAndRequestedNamesToTheCampaignLookup() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var ownerId = UUID.randomUUID();
    var names = List.of("tết vui");
    var candidate = new Candidate(campaignId, "Tết Vui", UPDATED_AT, UPDATED_AT.plusSeconds(60));
    when(campaigns.findNameMatches(ownerId, names)).thenReturn(List.of(candidate));

    assertThat(persistence.findByNormalizedNamesForOwner(ownerId, names))
        .containsExactly(candidate);
    verify(campaigns).findNameMatches(ownerId, names);
  }

  @Test
  void mapsDetailRowsToACampaignWithTargets() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var campaign = sampleCampaign();
    var entity = new CampaignEntity(campaign);
    UUID firstDevice = UUID.randomUUID();
    UUID secondDevice = UUID.randomUUID();
    when(campaigns.findDetailRows(campaignId, campaign.ownerUserId()))
        .thenReturn(
            List.of(new DetailRow(entity, firstDevice), new DetailRow(entity, secondDevice)));

    assertThat(persistence.findDetailForOwner(campaignId, campaign.ownerUserId()))
        .contains(new Detail(campaign, List.of(firstDevice, secondDevice)));
  }

  @Test
  void distinguishesAnEmptyTargetSetFromAMissingCampaign() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var campaign = sampleCampaign();
    when(campaigns.findDetailRows(campaignId, campaign.ownerUserId()))
        .thenReturn(List.of(new DetailRow(new CampaignEntity(campaign), null)));

    assertThat(persistence.findDetailForOwner(campaignId, campaign.ownerUserId()))
        .contains(new Detail(campaign, List.of()));
    assertThat(persistence.findDetailForOwner(UUID.randomUUID(), campaign.ownerUserId())).isEmpty();
  }

  @Test
  void updatesTheLockedEntityDetailsAndTimestamp() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var original = sampleCampaign();
    var entity = new CampaignEntity(original);
    var details =
        new Details(
            UUID.randomUUID(),
            "Updated",
            "Description",
            UPDATED_AT,
            UPDATED_AT.plusSeconds(120),
            0,
            null);
    var updated =
        new Campaign(
            campaignId,
            original.ownerUserId(),
            details,
            original.status(),
            original.createdAt(),
            UPDATED_AT.plusSeconds(1));
    when(entityManager.getReference(CampaignEntity.class, campaignId)).thenReturn(entity);

    persistence.update(updated);

    assertThat(entity.toDomain()).isEqualTo(updated);
  }

  @Test
  void locksTheOwnedCampaignForDeletion() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var campaign = sampleCampaign();
    when(campaigns.lockOwnedForDeletion(campaignId, campaign.ownerUserId()))
        .thenReturn(Optional.of(new CampaignEntity(campaign)));

    assertThat(persistence.findOwnedForDeletion(campaignId, campaign.ownerUserId()))
        .contains(campaign);
  }

  @Test
  void removesTheCampaignEntityForTheRequestedId() {
    var persistence = new CampaignPersistence(entityManager, campaigns);
    var entity = new CampaignEntity(sampleCampaign());
    when(entityManager.getReference(CampaignEntity.class, campaignId)).thenReturn(entity);

    persistence.delete(campaignId);

    verify(entityManager).remove(entity);
  }

  @Test
  void replacesOnlyChangedTargetsAndUpdatesTheCampaignTimestamp(@Mock CampaignEntity campaign) {
    var persistence = new CampaignPersistence(entityManager, campaigns);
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
    var persistence = new CampaignPersistence(entityManager, campaigns);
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

  private Campaign sampleCampaign() {
    var details =
        new Details(UUID.randomUUID(), "Demo", null, UPDATED_AT, UPDATED_AT.plusSeconds(60), 1, 5L);
    return new Campaign(
        campaignId, UUID.randomUUID(), details, Status.DRAFT, UPDATED_AT, UPDATED_AT);
  }
}
