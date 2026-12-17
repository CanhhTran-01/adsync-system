package com.adsync.ai.api;

import static com.adsync.ai.api.AiServerEvents.error;
import static com.adsync.ai.api.AiServerEvents.event;

import com.adsync.ai.application.AiScheduleDraftExplanationService;
import com.adsync.ai.application.AiSchedulingHistory;
import com.adsync.ai.application.AiSchedulingSession.Confirmation;
import com.adsync.ai.application.AiSchedulingSession.Report;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Component
@RequiredArgsConstructor
@Slf4j
class AiSchedulingDraftStream {
  private final AiSchedulingHistory history;
  private final AiScheduleDraftExplanationService explanations;

  Flux<ServerSentEvent<Object>> open(CurrentUser user, UUID id, Confirmation confirmation) {
    return Flux.concat(
            Mono.just(step("started")),
            Mono.fromCallable(() -> history.createOrResumeDraft(user, id, confirmation))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(report -> explain(user, id, report)))
        .onErrorResume(cause -> Mono.just(failed(cause)));
  }

  private Flux<ServerSentEvent<Object>> explain(CurrentUser user, UUID id, Report report) {
    var draft = report.draft();
    var ready = Flux.just(step("completed"), event("draft", draft));
    if (report.draftCommentary() != null) {
      return ready.concatWithValues(event("done", new Saved(id, report.draftCommentary())));
    }
    var text = new StringBuilder();
    return ready
        .concatWith(
            Flux.defer(() -> explanations.explain(user, draft.scheduleVersionId()))
                .subscribeOn(Schedulers.boundedElastic())
                .map(
                    token -> {
                      text.append(token);
                      return event("token", new Token("draft", token));
                    }))
        .concatWithValues(event("saving", Map.of()))
        .concatWith(
            Mono.fromCallable(() -> history.saveExplanation(user, id, text.toString()))
                .subscribeOn(Schedulers.boundedElastic())
                .map(saved -> event("done", new Saved(id, saved))));
  }

  private static ServerSentEvent<Object> step(String status) {
    return event("step", new Step("draft", status));
  }

  private static ServerSentEvent<Object> failed(Throwable cause) {
    if (cause instanceof AppException exception) {
      return error(exception.getErrorCode());
    }
    log.error("Không thể hoàn tất bản nháp trong phiên lập lịch AI", cause);
    return error(ErrorCode.AI_EXPLANATION_FAILED);
  }

  record Step(String step, String status) {}

  record Token(String step, String text) {}

  record Saved(UUID id, String explanation) {}
}
