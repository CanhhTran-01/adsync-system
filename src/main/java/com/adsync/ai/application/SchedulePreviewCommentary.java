package com.adsync.ai.application;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import java.time.ZoneId;
import reactor.core.publisher.Flux;

public interface SchedulePreviewCommentary {
  Flux<String> explainCampaigns(Preview preview);

  Flux<String> explainWindow(Preview preview, ZoneId zone);
}
