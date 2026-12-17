package com.adsync.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.OperationsSummary.HistoryEntry;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OperationsSummaryHistoryServiceTest {
  private final CurrentUser admin =
      new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
  private final OperationsSummarySessions sessions = mock(OperationsSummarySessions.class);
  private final OperationsSummaryHistoryService history =
      new OperationsSummaryHistoryService(sessions);

  @Test
  void pagesOnlyTheCurrentAccountsHistory() {
    var window = new OperationsSummary.Window(Instant.EPOCH, Instant.EPOCH.plusSeconds(1));
    var entries =
        IntStream.range(0, 11)
            .mapToObj(index -> new HistoryEntry(UUID.randomUUID(), window))
            .toList();
    when(sessions.list(admin, 20, 11)).thenReturn(entries);

    var page = history.list(admin, 2);

    assertThat(page.items()).containsExactlyElementsOf(entries.subList(0, 10));
    assertThat(page.hasNext()).isTrue();
  }

  @Test
  void treatsMissingAndOtherAccountsSessionsTheSameForReadAndDelete() {
    var id = UUID.randomUUID();
    when(sessions.find(admin, id)).thenReturn(Optional.empty());
    when(sessions.delete(admin, id)).thenReturn(false);

    assertThatThrownBy(() -> history.get(admin, id))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.AI_OPERATIONS_SESSION_NOT_FOUND));
    assertThatThrownBy(() -> history.delete(admin, id))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.AI_OPERATIONS_SESSION_NOT_FOUND));
  }
}
