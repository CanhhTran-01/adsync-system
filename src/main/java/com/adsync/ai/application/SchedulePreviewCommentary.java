package com.adsync.ai.application;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import reactor.core.publisher.Flux;

public interface SchedulePreviewCommentary {
  Flux<String> explainCampaigns(Preview preview);

  Flux<String> explainWindow(Preview preview);
}
