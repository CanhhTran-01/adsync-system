package com.adsync.device.api;

import com.adsync.device.application.PlaybackLogQueryService;
import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class PlaybackLogController {
  private final PlaybackLogQueryService logs;

  @GetMapping("/api/v1/playback-logs")
  PlaybackLogPage list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(required = false) UUID deviceId,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return PlaybackLogPage.from(
        logs.list(user, new Filter(deviceId, from, to), PageRequest.of(page, size)));
  }

  record PlaybackLogPage(List<Item> items, int page, int size, long totalElements, int totalPages) {
    static PlaybackLogPage from(Page<Log> results) {
      return new PlaybackLogPage(
          results.map(Item::from).getContent(),
          results.getNumber(),
          results.getSize(),
          results.getTotalElements(),
          results.getTotalPages());
    }
  }

  record Item(
      UUID playbackLogId,
      UUID eventId,
      UUID deviceId,
      UUID mediaId,
      UUID campaignId,
      UUID scheduleEntryId,
      Instant startedAt,
      Instant endedAt,
      String result,
      Instant receivedAt) {
    private static Item from(Log log) {
      var event = log.event();
      return new Item(
          log.id(),
          event.eventId(),
          log.deviceId(),
          event.mediaId(),
          event.campaignId(),
          event.scheduleEntryId(),
          event.startedAt(),
          event.endedAt(),
          event.result(),
          log.receivedAt());
    }
  }
}
