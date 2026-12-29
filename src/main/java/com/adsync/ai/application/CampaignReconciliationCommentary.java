package com.adsync.ai.application;

import com.adsync.ai.application.CampaignReconciliation.Step;
import reactor.core.publisher.Flux;

public interface CampaignReconciliationCommentary {
  record Goal(String playTarget) {}

  record Comparison(long planned, long completed, int devices, long incomplete) {}

  Flux<String> explain(Step step, Object evidence, String note);
}
