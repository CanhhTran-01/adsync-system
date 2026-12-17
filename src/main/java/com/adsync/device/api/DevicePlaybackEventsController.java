package com.adsync.device.api;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DevicePlaybackEventIngestion;
import com.adsync.device.application.DevicePlaybackEventIngestion.Result;
import com.adsync.device.domain.PlaybackEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class DevicePlaybackEventsController {
  static final String PATH = "/api/v1/devices/{deviceId}/playback-events";
  private final DevicePlaybackEventIngestion playbackEvents;

  @PostMapping(PATH)
  Result ingest(
      @AuthenticationPrincipal UUID authenticatedDevice,
      @PathVariable UUID deviceId,
      @Valid @RequestBody BatchRequest request) {
    if (!deviceId.equals(authenticatedDevice)) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
    return playbackEvents.ingest(
        authenticatedDevice, request.events().stream().map(EventRequest::toDomain).toList());
  }

  record BatchRequest(@NotEmpty @Size(max = 100) List<@NotNull @Valid EventRequest> events) {}

  record EventRequest(
      @NotNull UUID eventId,
      UUID mediaId,
      UUID campaignId,
      UUID scheduleEntryId,
      @NotNull Instant startedAt,
      @NotNull Instant endedAt,
      @NotBlank @Size(max = 32) String result,
      @Min(0) int assignmentVersion) {
    PlaybackEvent toDomain() {
      return new PlaybackEvent(
          eventId,
          mediaId,
          campaignId,
          scheduleEntryId,
          startedAt,
          endedAt,
          result,
          assignmentVersion);
    }
  }
}
