package com.adsync.ai.application;

import com.adsync.ai.application.AiScheduleDraftExplanationService.Facts;
import reactor.core.publisher.Flux;

public interface ScheduleDraftCommentary {
  Flux<String> explain(Facts facts);
}
