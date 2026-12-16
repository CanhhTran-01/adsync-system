package com.adsync.ai.api;

import com.adsync.common.error.ErrorCode;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

final class AiServerEvents {
  private AiServerEvents() {}

  static ResponseEntity<Flux<ServerSentEvent<Object>>> response(
      Flux<ServerSentEvent<Object>> events) {
    var heartbeat =
        Flux.interval(Duration.ofSeconds(15))
            .map(tick -> ServerSentEvent.<Object>builder().comment("keep-alive").build());
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_EVENT_STREAM)
        .cacheControl(CacheControl.noStore())
        .header("X-Accel-Buffering", "no")
        .body(
            Flux.merge(events, heartbeat)
                .takeUntil(item -> "done".equals(item.event()) || "error".equals(item.event())));
  }

  static ServerSentEvent<Object> event(String name, Object data) {
    return ServerSentEvent.builder(data).event(name).build();
  }

  static ServerSentEvent<Object> error(ErrorCode code) {
    return event("error", new Failure(code.getCode(), code.getHttpStatus().value()));
  }

  private record Failure(String code, int status) {}
}
