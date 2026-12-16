package com.adsync.ai.api;

import com.adsync.ai.application.AiSchedulingPreviewService;
import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.ai.application.SchedulePreviewCommentary;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Map;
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

  Flux<ServerSentEvent<Object>> open(CurrentUser user, String text, ZonedDateTime referenceTime) {
    // Tách việc gọi model đồng bộ khỏi luồng ghi SSE để gửi tiến độ ngay.
    var events =
        Flux.concat(
                Mono.just(step("campaigns", "started")),
                Mono.fromCallable(() -> previews.preview(user, text, referenceTime))
                    .subscribeOn(Schedulers.boundedElastic())
                    .flatMapMany(this::previewEvents))
            .onErrorResume(error -> Mono.just(failed(error)));
    var heartbeat =
        Flux.interval(Duration.ofSeconds(15))
            .map(tick -> ServerSentEvent.<Object>builder().comment("keep-alive").build());
    return Flux.merge(events, heartbeat)
        .takeUntil(item -> "done".equals(item.event()) || "error".equals(item.event()));
  }

  private Flux<ServerSentEvent<Object>> previewEvents(Preview preview) {
    // Trả dữ liệu xác nhận ngay khi có, trong khi lời giải thích tiếp tục được stream.
    return Flux.concat(
        Flux.just(
            step("campaigns", "completed"),
            step("window", "started"),
            step("window", "completed"),
            event("preview", AiSchedulingPreviewResponse.from(preview))),
        Flux.defer(() -> commentary.explainCampaigns(preview))
            .map(text -> event("token", new Token("campaigns", text))),
        Flux.defer(() -> commentary.explainWindow(preview))
            .map(text -> event("token", new Token("window", text))),
        Mono.just(event("done", Map.of())));
  }

  private static ServerSentEvent<Object> failed(Throwable error) {
    if (error instanceof AppException exception) {
      return event("error", Failure.from(exception.getErrorCode()));
    }
    log.error("Không thể gửi kết quả xem trước lịch AI", error);
    return event("error", Failure.from(ErrorCode.AI_PREVIEW_FAILED));
  }

  private static ServerSentEvent<Object> step(String name, String status) {
    return event("step", new Step(name, status));
  }

  private static ServerSentEvent<Object> event(String name, Object data) {
    return ServerSentEvent.builder(data).event(name).build();
  }

  record Step(String step, String status) {}

  record Token(String step, String text) {}

  record Failure(String code, int status) {
    static Failure from(ErrorCode error) {
      return new Failure(error.getCode(), error.getHttpStatus().value());
    }
  }
}
