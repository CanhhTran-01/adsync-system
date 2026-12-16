package com.adsync.ai.api;

import static com.adsync.ai.api.AiServerEvents.error;
import static com.adsync.ai.api.AiServerEvents.event;

import com.adsync.ai.application.AiScheduleDraftExplanationService;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/ai/scheduling/drafts")
@RequiredArgsConstructor
@Slf4j
class AiScheduleDraftExplanationController {
  private final AiScheduleDraftExplanationService explanations;

  @PostMapping(path = "/{draftId}/explanation", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  ResponseEntity<Flux<ServerSentEvent<Object>>> explain(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID draftId) {
    var tokens = explanations.explain(user, draftId);
    return AiServerEvents.response(
        tokens
            .map(text -> event("token", new Token(text)))
            .concatWith(Mono.just(event("done", Map.of())))
            .onErrorResume(cause -> Mono.just(failed(cause))));
  }

  private static ServerSentEvent<Object> failed(Throwable cause) {
    if (cause instanceof AppException exception) {
      return error(exception.getErrorCode());
    }
    log.error("Không thể gửi lời giải thích bản nháp Timefold", cause);
    return error(ErrorCode.AI_EXPLANATION_FAILED);
  }

  record Token(String text) {}
}
