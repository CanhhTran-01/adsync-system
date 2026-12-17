package com.adsync.device.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.api.DevicePlaybackEventsController.BatchRequest;
import com.adsync.device.api.DevicePlaybackEventsController.EventRequest;
import com.adsync.device.application.DevicePlaybackEventIngestion;
import com.adsync.device.application.DevicePlaybackEventIngestion.Result;
import jakarta.validation.Validation;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DevicePlaybackEventsControllerTest {
  private final UUID device = UUID.randomUUID();
  private final DevicePlaybackEventIngestion playbackEvents =
      mock(DevicePlaybackEventIngestion.class);
  private final DevicePlaybackEventsController controller =
      new DevicePlaybackEventsController(playbackEvents);
  private final EventRequest event =
      new EventRequest(
          UUID.randomUUID(),
          UUID.randomUUID(),
          null,
          null,
          Instant.EPOCH,
          Instant.EPOCH,
          "FAILED",
          2);

  @Test
  void returnsInsertAndDuplicateCountsForTheAuthenticatedDevice() {
    var result = new Result(0, 1);
    when(playbackEvents.ingest(device, List.of(event.toDomain()))).thenReturn(result);

    assertThat(controller.ingest(device, device, new BatchRequest(List.of(event))))
        .isEqualTo(result);
  }

  @Test
  void forbidsUsingAnotherDevicesPath() {
    assertThatThrownBy(
            () -> controller.ingest(device, UUID.randomUUID(), new BatchRequest(List.of(event))))
        .isInstanceOfSatisfying(
            AppException.class,
            exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(playbackEvents);
  }

  @Test
  void requiresAValidEventBatchAndBoundsItsSize() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      assertThat(validator.validate(new BatchRequest(null))).hasSize(1);
      assertThat(validator.validate(new BatchRequest(List.of()))).hasSize(1);
      assertThat(validator.validate(new BatchRequest(Collections.singletonList(null)))).hasSize(1);
      assertThat(validator.validate(new BatchRequest(Collections.nCopies(100, event)))).isEmpty();
      assertThat(validator.validate(new BatchRequest(Collections.nCopies(101, event)))).hasSize(1);
      assertThat(
              validator.validate(
                  new BatchRequest(
                      List.of(new EventRequest(null, null, null, null, null, null, " ", 0)))))
          .hasSize(4);
    }
  }
}
