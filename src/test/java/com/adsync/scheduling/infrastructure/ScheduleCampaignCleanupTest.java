package com.adsync.scheduling.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ScheduleCampaignCleanupTest {
  private final UUID campaignId = UUID.randomUUID();
  @Mock private JpaScheduleVersions versions;
  @Mock private EntityManager entityManager;
  @Mock private Query deleteQuery;
  @Mock private TypedQuery<UUID> remainingQuery;

  @Test
  void findsNoScheduleReferencesAndSkipsWrites() {
    when(versions.lockReferencingCampaign(campaignId)).thenReturn(List.of());

    cleanup().removeDraftReferences(campaignId);

    verifyNoInteractions(entityManager);
  }

  @ParameterizedTest
  @EnumSource(
      value = Status.class,
      names = {"APPROVED", "PUBLISHED", "SUPERSEDED"})
  void blocksDeletionWhenAnyAffectedVersionIsProtected(Status status) {
    when(versions.lockReferencingCampaign(campaignId))
        .thenReturn(List.of(version(Status.DRAFT), version(status)));

    assertThatThrownBy(() -> cleanup().removeDraftReferences(campaignId))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.CAMPAIGN_HAS_SCHEDULE_HISTORY));
    verifyNoInteractions(entityManager);
  }

  @Test
  void removesEmptyDraftsAndClearsTheScoreOfDraftsWithRemainingEntries() {
    var emptyDraft = version(Status.DRAFT);
    var sharedDraft = spy(version(Status.DRAFT));
    UUID sharedId = sharedDraft.getId();
    var versionIds = List.of(emptyDraft.getId(), sharedId);
    when(versions.lockReferencingCampaign(campaignId)).thenReturn(List.of(emptyDraft, sharedDraft));
    when(entityManager.createQuery(anyString())).thenReturn(deleteQuery);
    when(deleteQuery.setParameter("campaignId", campaignId)).thenReturn(deleteQuery);
    when(deleteQuery.setParameter("versionIds", versionIds)).thenReturn(deleteQuery);
    when(entityManager.createQuery(anyString(), eq(UUID.class))).thenReturn(remainingQuery);
    when(remainingQuery.setParameter("versionIds", versionIds)).thenReturn(remainingQuery);
    when(remainingQuery.getResultList()).thenReturn(List.of(sharedId));

    cleanup().removeDraftReferences(campaignId);

    var calls = inOrder(versions, deleteQuery, remainingQuery, entityManager, sharedDraft);
    calls.verify(versions).lockReferencingCampaign(campaignId);
    calls.verify(deleteQuery).setParameter("campaignId", campaignId);
    calls.verify(deleteQuery).setParameter("versionIds", versionIds);
    calls.verify(deleteQuery).executeUpdate();
    calls.verify(remainingQuery).getResultList();
    calls.verify(entityManager).remove(emptyDraft);
    calls.verify(sharedDraft).clearSolverScore();
    verify(entityManager, never()).remove(sharedDraft);
  }

  private ScheduleCampaignCleanup cleanup() {
    return new ScheduleCampaignCleanup(versions, entityManager);
  }

  private static ScheduleVersionEntity version(Status status) {
    return new ScheduleVersionEntity(
        new ScheduleVersion(
            UUID.randomUUID(),
            1,
            status,
            "0hard/0soft",
            UUID.randomUUID(),
            Instant.EPOCH,
            null,
            null));
  }
}
