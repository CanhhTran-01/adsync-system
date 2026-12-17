package com.adsync.ai.application;

import com.adsync.ai.application.OperationsSummary.Step;
import reactor.core.publisher.Flux;

public interface OperationsSummaryCommentary {
  Flux<String> explain(Step step, Object facts, String note);
}
