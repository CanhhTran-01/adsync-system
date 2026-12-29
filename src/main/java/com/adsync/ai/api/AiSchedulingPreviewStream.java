package com.adsync.ai.api;

import static com.adsync.ai.api.AiServerEvents.error;
import static com.adsync.ai.api.AiServerEvents.event;

import com.adsync.ai.application.AiSchedulingHistory;
import com.adsync.ai.application.AiSchedulingPreviewService;
import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.ai.application.AiSchedulingSession.Analysis;
import com.adsync.ai.application.SchedulePreviewCommentary;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import java.time.ZonedDateTime;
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
class AiSchedulingPreviewStream {
  private final AiSchedulingPreviewService previews;
  private final SchedulePreviewCommentary commentary;
  private final AiSchedulingHistory history;

  Flux<ServerSentEvent<Object>> open(CurrentUser user, String text, ZonedDateTime referenceTime) {
    // Tách việc gọi model đồng bộ khỏi luồng ghi SSE để gửi tiến độ ngay.
    return Flux.concat(
            Mono.just(step("campaigns", "started")),
            Mono.fromCallable(() -> previews.preview(user, text, referenceTime))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(preview -> previewEvents(user, text, referenceTime, preview)))
        .onErrorResume(error -> Mono.just(failed(error)));
  }

  private Flux<ServerSentEvent<Object>> previewEvents(
      CurrentUser user, String request, ZonedDateTime referenceTime, Preview preview) {
    var campaigns = new StringBuilder();
    var window = new StringBuilder();
    // Gửi hết lời bình của bước hiện tại trước khi chuyển sang bước kế tiếp.
    return Flux.concat(
        Mono.just(step("campaigns", "completed")),
        Mono.just(event("preview", AiSchedulingPreviewResponse.from(preview))),
        tokens("campaigns", Flux.defer(() -> commentary.explainCampaigns(preview)), campaigns),
        Flux.just(step("window", "started"), step("window", "completed")),
        tokens(
            "window",
            Flux.defer(() -> commentary.explainWindow(preview, referenceTime.getZone())),
            window),
        Mono.fromCallable(
                () ->
                    history.saveAnalysis(
                        user,
                        referenceTime.toInstant(),
                        new Analysis(request, preview, campaigns.toString(), window.toString())))
            .subscribeOn(Schedulers.boundedElastic())
            .map(id -> event("done", new Saved(id))));
  }

  private static Flux<ServerSentEvent<Object>> tokens(
      String step, Flux<String> text, StringBuilder explanation) {
    return text.skipWhile(String::isBlank)
        .switchIfEmpty(Flux.error(new AppException(ErrorCode.AI_INVALID_RESPONSE)))
        .map(
            token -> {
              explanation.append(token);
              return event("token", new Token(step, token));
            });
  }

  private static ServerSentEvent<Object> failed(Throwable error) {
    if (error instanceof AppException exception) {
      return error(exception.getErrorCode());
    }
    log.error("Không thể gửi kết quả xem trước lịch AI", error);
    return error(ErrorCode.AI_PREVIEW_FAILED);
  }

  private static ServerSentEvent<Object> step(String name, String status) {
    return event("step", new Step(name, status));
  }

  record Step(String step, String status) {}

  record Token(String step, String text) {}

  record Saved(UUID id) {}
}
