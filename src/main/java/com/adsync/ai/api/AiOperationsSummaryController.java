package com.adsync.ai.api;

import static com.adsync.ai.api.AiServerEvents.error;
import static com.adsync.ai.api.AiServerEvents.event;

import com.adsync.ai.application.AiOperationsSummaryService;
import com.adsync.ai.application.AiOperationsSummaryService.Update;
import com.adsync.ai.application.OperationsSummary;
import com.adsync.ai.application.OperationsSummary.HistoryPage;
import com.adsync.ai.application.OperationsSummaryHistoryService;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/ai/operations")
@RequiredArgsConstructor
@Slf4j
class AiOperationsSummaryController {
  private final AiOperationsSummaryService summaries;
  private final OperationsSummaryHistoryService history;

  @PostMapping(path = "/summary", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  ResponseEntity<Flux<ServerSentEvent<Object>>> summarize(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody SummaryRequest request) {
    return AiServerEvents.response(
        summaries
            .summarize(user, request.note(), Instant.now())
            .map(AiOperationsSummaryController::toEvent)
            .onErrorResume(cause -> Mono.just(failed(cause))));
  }

  @GetMapping("/sessions")
  ResponseEntity<HistoryPage> list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.list(user, page));
  }

  @GetMapping("/sessions/{id}")
  ResponseEntity<OperationsSummary> get(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.get(user, id));
  }

  @DeleteMapping("/sessions/{id}")
  ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
    history.delete(user, id);
    return ResponseEntity.noContent().build();
  }

  private static ServerSentEvent<Object> toEvent(Update update) {
    return switch (update) {
      case Update.Period period -> event("period", period.window());
      case Update.Progress progress -> event("step", progress);
      case Update.Metrics metrics -> event("metrics", metrics);
      case Update.Token token -> event("token", token);
      case Update.Saving ignored -> event("saving", Map.of());
      case Update.Saved saved -> event("done", saved);
    };
  }

  private static ServerSentEvent<Object> failed(Throwable cause) {
    if (cause instanceof AppException exception) {
      return error(exception.getErrorCode());
    }
    log.error("Không thể hoàn tất tóm tắt vận hành", cause);
    return error(ErrorCode.AI_OPERATIONS_FAILED);
  }

  record SummaryRequest(@Size(max = 1000) String note) {}
}
