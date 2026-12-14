package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.device.domain.Device.ApprovalStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class DevicePersistenceTest {
  @Test
  void passesDeviceAndOperatorIdsToReservationQuery() {
    var repository = mock(JpaDevices.class);
    var persistence = new DevicePersistence(repository);
    var id = UUID.randomUUID();
    var operatorId = UUID.randomUUID();
    var now = Instant.parse("2026-12-15T01:00:00Z");
    persistence.reserveAvailable(id, operatorId, now);

    verify(repository).reserveAvailable(id, operatorId, now);
  }

  @Test
  void filtersByApprovalStatusBeforePaging() {
    var repository = mock(JpaDevices.class);
    var page = PageRequest.of(1, 20);
    when(repository.findAllByApprovalStatus(ApprovalStatus.PENDING, page))
        .thenReturn(Page.empty(page));

    assertThat(new DevicePersistence(repository).list(ApprovalStatus.PENDING, page).getPageable())
        .isEqualTo(page);
  }

  @Test
  void filtersByOperatorAndApprovalStatusBeforePaging() {
    var repository = mock(JpaDevices.class);
    var operatorId = UUID.randomUUID();
    var page = PageRequest.of(1, 20);
    when(repository.findAllByOperatorUserIdAndApprovalStatus(
            operatorId, ApprovalStatus.PENDING, page))
        .thenReturn(Page.empty(page));

    assertThat(
            new DevicePersistence(repository)
                .listForOperator(operatorId, ApprovalStatus.PENDING, page)
                .getPageable())
        .isEqualTo(page);
  }

  @Test
  void availableDevicesAreApprovedAndUnassigned() {
    var repository = mock(JpaDevices.class);
    var page = PageRequest.of(0, 20);
    when(repository.findAllByOperatorUserIdIsNullAndApprovalStatus(ApprovalStatus.APPROVED, page))
        .thenReturn(Page.empty(page));

    assertThat(new DevicePersistence(repository).listAvailable(page).getPageable()).isEqualTo(page);
  }
}
