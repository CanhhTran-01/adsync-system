package com.adsync.ai.application;

import java.time.Duration;
import reactor.core.publisher.Flux;

public final class CommentaryText {
  private CommentaryText() {}

  // Chỉ chia phần văn bản có sẵn. Giữ khoảng trắng để ghép lại đúng nội dung trong lịch sử.
  public static Flux<String> stream(String text) {
    if (text.isEmpty()) return Flux.empty();
    return Flux.fromArray(text.split("(?= )")).delayElements(Duration.ofMillis(45));
  }
}
