package com.adsync.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ScheduleApprovalServiceTest {
  private static final Instant CREATED_AT = Instant.parse("2026-12-16T10:00:00Z");
  private final ScheduleLifecycle approvals = mock(ScheduleLifecycle.class);
  private final ScheduleApprovalService service = new ScheduleApprovalService(approvals);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "owner@example.test", "Owner", Role.USER);
  private final UUID versionId = UUID.randomUUID();

  @Test
  void recordsApprovalAfterLockingTheVersionOwnedByTheCurrentUser() {
    var draft = version(Status.DRAFT, null);
    when(approvals.findOwnedForUpdate(versionId, user.id())).thenReturn(Optional.of(draft));
    var before = Instant.now().truncatedTo(ChronoUnit.MICROS);

    var approved = service.approve(user, versionId);

    assertThat(approved.status()).isEqualTo(Status.APPROVED);
    assertThat(approved.approvedAt()).isBetween(before, Instant.now());
    assertThat(approved.approvedAt().getNano() % 1_000).isZero();
    assertThat(approved)
        .usingRecursiveComparison()
        .ignoringFields("status", "approvedAt")
        .isEqualTo(draft);
    var calls = inOrder(approvals);
    calls.verify(approvals).findOwnedForUpdate(versionId, user.id());
    calls.verify(approvals).save(approved);
  }

  @Test
  void keepsTheFirstApprovalOnRetry() {
    var alreadyApproved = version(Status.APPROVED, CREATED_AT.plusSeconds(30));
    when(approvals.findOwnedForUpdate(versionId, user.id()))
        .thenReturn(Optional.of(alreadyApproved));

    assertThat(service.approve(user, versionId)).isSameAs(alreadyApproved);
    verify(approvals, never()).save(any());
  }

  @ParameterizedTest
  @EnumSource(
      value = Status.class,
      names = {"PUBLISHED", "SUPERSEDED"})
  void rejectsSchedulesThatHaveMovedBeyondApproval(Status state) {
    when(approvals.findOwnedForUpdate(versionId, user.id()))
        .thenReturn(Optional.of(version(state, CREATED_AT.plusSeconds(30))));

    assertThatThrownBy(() -> service.approve(user, versionId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.SCHEDULE_NOT_DRAFT));
    verify(approvals, never()).save(any());
  }

  @Test
  void returnsNotFoundForAnUnknownOrUnownedVersion() {
    when(approvals.findOwnedForUpdate(versionId, user.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.approve(user, versionId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.SCHEDULE_NOT_FOUND));
    verify(approvals, never()).save(any());
  }

  @Test
  void deniesAnAdministratorWithoutLookingUpTheVersion() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> service.approve(admin, versionId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(approvals);
  }

  private ScheduleVersion version(Status status, Instant approvedAt) {
    return new ScheduleVersion(
        versionId, 1, status, "0hard/0soft", user.id(), CREATED_AT, approvedAt, null);
  }
}
