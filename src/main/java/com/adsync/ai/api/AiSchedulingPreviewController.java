package com.adsync.ai.api;

import com.adsync.identity.application.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/ai/scheduling")
@RequiredArgsConstructor
class AiSchedulingPreviewController {
  private final AiSchedulingPreviewStream previews;

  @PostMapping(path = "/preview", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  ResponseEntity<Flux<ServerSentEvent<Object>>> preview(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody PreviewRequest request) {
    var referenceTime = ZonedDateTime.now(request.timeZone());
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_EVENT_STREAM)
        .cacheControl(CacheControl.noStore())
        .header("X-Accel-Buffering", "no")
        .body(previews.open(user, request.text(), referenceTime));
  }

  record PreviewRequest(@NotBlank @Size(max = 2000) String text, @NotNull ZoneId timeZone) {}
}
