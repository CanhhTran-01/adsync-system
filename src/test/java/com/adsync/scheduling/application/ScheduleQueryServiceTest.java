package com.adsync.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class ScheduleQueryServiceTest {
  private final ScheduleQueries schedules = mock(ScheduleQueries.class);
  private final ScheduleQueryService service = new ScheduleQueryService(schedules);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "operator@example.test", "Operator", Role.USER);
  private final UUID versionId = UUID.randomUUID();

  @Test
  void listsVersionsForTheCurrentUserAndPassesTheRequestedPage() {
    var version =
        new ScheduleVersion(
            versionId, 1, Status.DRAFT, "0hard/0soft", user.id(), Instant.EPOCH, null, null);
    var page = PageRequest.of(0, 20);
    var result = new PageImpl<>(List.of(version), page, 1);
    when(schedules.listForOwner(user.id(), page)).thenReturn(result);

    assertThat(service.list(user, page)).isSameAs(result);
  }

  @Test
  void deniesAnAdministratorBeforeListingScheduleVersions() {
    var admin =
        new CurrentUser(UUID.randomUUID(), "admin@example.test", "Administrator", Role.ADMIN);

    assertThatThrownBy(() -> service.list(admin, PageRequest.of(0, 20)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(schedules);
  }

  @Test
  void loadsAnOwnedVersionUsingTheCurrentUserId() {
    var version =
        new ScheduleVersion(
            versionId,
            1,
            Status.PUBLISHED,
            "0hard/0soft",
            user.id(),
            Instant.EPOCH,
            Instant.EPOCH,
            Instant.EPOCH.plusSeconds(1));
    var detail = new Detail(version, List.of());
    when(schedules.findOwnedDetail(versionId, user.id())).thenReturn(Optional.of(detail));

    assertThat(service.get(user, versionId)).isSameAs(detail);
  }

  @Test
  void returnsNotFoundWhenTheVersionIsUnknownOrNotOwned() {
    when(schedules.findOwnedDetail(versionId, user.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.get(user, versionId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.SCHEDULE_NOT_FOUND));
  }

  @Test
  void deniesAnAdministratorBeforeLoadingScheduleDetails() {
    var admin =
        new CurrentUser(UUID.randomUUID(), "admin@example.test", "Administrator", Role.ADMIN);

    assertThatThrownBy(() -> service.get(admin, versionId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(schedules);
  }
}
