package com.adsync.ai.application;

import com.adsync.ai.application.CampaignReconciliation.Step;
import reactor.core.publisher.Flux;

public interface CampaignReconciliationCommentary {
  Flux<String> explain(Step step, Object evidence, String note);
}
