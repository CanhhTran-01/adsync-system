package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class PlaybackLogQueryServiceTest {
  private final PlaybackLogs logs = mock(PlaybackLogs.class);
  private final PlaybackLogQueryService service = new PlaybackLogQueryService(logs);
  private final PageRequest page = PageRequest.of(1, 20);
  private final Filter filter =
      new Filter(
          UUID.randomUUID(),
          Instant.parse("2026-12-16T10:00:00Z"),
          Instant.parse("2026-12-16T11:00:00Z"));
  private final CurrentUser admin =
      new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
  private final CurrentUser operator =
      new CurrentUser(UUID.randomUUID(), "operator@example.test", "Operator", Role.USER);

  @Test
  void appliesTheRequestedFiltersWithoutAnOperatorRestrictionForAnAdministrator() {
    Page<Log> result = Page.empty(page);
    when(logs.findAll(filter, page)).thenReturn(result);

    assertThat(service.list(admin, filter, page)).isSameAs(result);
    verify(logs).findAll(filter, page);
    verifyNoMoreInteractions(logs);
  }

  @Test
  void scopesTheFilteredPageToTheAuthenticatedOperator() {
    Page<Log> result = Page.empty(page);
    when(logs.findForOperator(operator.id(), filter, page)).thenReturn(result);

    assertThat(service.list(operator, filter, page)).isSameAs(result);
    verify(logs).findForOperator(operator.id(), filter, page);
    verifyNoMoreInteractions(logs);
  }

  @Test
  void rejectsAnEmptyOrReversedTimeWindowBeforeQuerying() {
    for (var invalidEnd : new Instant[] {filter.from(), filter.from().minusSeconds(1)}) {
      var invalid = new Filter(null, filter.from(), invalidEnd);
      assertThatThrownBy(() -> service.list(operator, invalid, page))
          .isInstanceOfSatisfying(
              AppException.class,
              error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    verifyNoInteractions(logs);
  }
}
