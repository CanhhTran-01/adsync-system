package com.adsync.ai.api;

import com.adsync.ai.application.AiSchedulingHistory;
import com.adsync.ai.application.AiSchedulingSession.Confirmation;
import com.adsync.ai.application.AiSchedulingSession.Draft;
import com.adsync.ai.application.AiSchedulingSession.HistoryPage;
import com.adsync.ai.application.AiSchedulingSession.Window;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

@RestController
@RequestMapping("/api/v1/ai/scheduling/sessions")
@RequiredArgsConstructor
class AiSchedulingSessionsController {
  private final AiSchedulingHistory history;
  private final AiSchedulingDraftStream drafts;

  @GetMapping
  ResponseEntity<HistoryPage> list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.list(user, page));
  }

  @GetMapping("/{id}")
  ResponseEntity<SessionResponse> get(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
    var session = history.get(user, id);
    var report = session.report();
    var analysis = report.analysis();
    var response =
        new SessionResponse(
            id,
            session.window(),
            analysis.request(),
            AiSchedulingPreviewResponse.from(analysis.preview()),
            analysis.campaignCommentary(),
            analysis.windowCommentary(),
            report.draft(),
            report.draftCommentary());
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
  }

  @DeleteMapping("/{id}")
  ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
    history.delete(user, id);
    return ResponseEntity.noContent().build();
  }

  @PostMapping(path = "/{id}/draft", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  ResponseEntity<Flux<ServerSentEvent<Object>>> draft(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID id,
      @Valid @RequestBody(required = false) DraftRequest request) {
    var confirmation =
        request == null
            ? null
            : new Confirmation(request.campaignIds(), request.startAt(), request.endAt());
    return AiServerEvents.response(drafts.open(user, id, confirmation));
  }

  record DraftRequest(
      @NotEmpty List<@NotNull UUID> campaignIds,
      @NotNull Instant startAt,
      @NotNull Instant endAt) {}

  record SessionResponse(
      UUID id,
      Window window,
      String request,
      AiSchedulingPreviewResponse preview,
      String campaignCommentary,
      String windowCommentary,
      Draft draft,
      String draftCommentary) {}
}
