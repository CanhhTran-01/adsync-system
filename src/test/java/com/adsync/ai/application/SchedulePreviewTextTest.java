package com.adsync.ai.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SchedulePreviewTextTest {
  private final SchedulePreviewText commentary = new SchedulePreviewText();
  private static final Instant START = Instant.parse("2026-12-29T17:00:00Z");

  @Test
  void formatsTheRequestedTimeZoneAndOnlyAsksForMissingInputs() {
    var candidate = new Candidate(UUID.randomUUID(), "Tết", START, START.plusSeconds(7200));
    var preview =
        new Preview(
            List.of(new NameMatch("Tết", List.of(candidate))), START, START.plusSeconds(3600));
    assertThat(commentary.explainCampaigns(preview).blockFirst())
        .isEqualTo("Đã khớp 1/1 chiến dịch.");
    assertThat(commentary.explainWindow(preview, ZoneId.of("Asia/Ho_Chi_Minh")).blockFirst())
        .contains("00:00:00 30/12/2026", "01:00:00 30/12/2026", "giờ Việt Nam")
        .doesNotContain("UTC", "thiếu");
    assertThat(commentary.explainWindow(preview, ZoneId.of("Asia/Saigon")).blockFirst())
        .contains("00:00:00 30/12/2026", "giờ Việt Nam");
    assertThat(commentary.explainWindow(preview, ZoneId.of("America/New_York")).blockFirst())
        .contains("12:00:00 29/12/2026");
  }

  @Test
  void asksToCompleteOnlyTheMissingBound() {
    var preview = new Preview(List.of(), START, null);
    assertThat(commentary.explainWindow(preview, ZoneId.of("Asia/Ho_Chi_Minh")).blockFirst())
        .contains("kết thúc chưa có", "bổ sung");
    assertThat(commentary.explainCampaigns(preview).blockFirst()).contains("Chưa xác định");
  }
}
