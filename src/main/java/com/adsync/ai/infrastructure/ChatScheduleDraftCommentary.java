package com.adsync.ai.infrastructure;

import com.adsync.ai.application.AiScheduleDraftExplanationService.Facts;
import com.adsync.ai.application.ScheduleDraftCommentary;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
@RequiredArgsConstructor
class ChatScheduleDraftCommentary implements ScheduleDraftCommentary {
  private final ReportAdvice advice;

  @Override
  public Flux<String> explain(Facts facts) {
    if (facts.scheduledEntries() == 0) {
      return advice.explain(
          "Phiên bản %d chưa xếp được lượt phát nào.".formatted(facts.versionNumber()),
          "",
          List.of(
              "Hãy kiểm tra khoảng hiệu lực của chiến dịch.",
              "Kiểm tra thời lượng media và thời gian trống trên từng thiết bị."));
    }
    // Khung giờ chi tiết được client định dạng theo múi giờ đang xem lịch.
    String text =
        "Phiên bản %d có %d lượt phát dự kiến cho %d chiến dịch trên %d thiết bị."
            .formatted(
                facts.versionNumber(),
                facts.scheduledEntries(),
                facts.scheduledCampaigns(),
                facts.scheduledDevices());
    if (facts.solverScore() != null) text += " Điểm Timefold " + facts.solverScore() + ".";
    return advice.explain(
        text,
        "",
        List.of(
            "Mở Lịch phát để kiểm tra thời điểm từng lượt trên thiết bị.",
            "Đối chiếu số lượt dự kiến với mục tiêu của từng chiến dịch trước khi duyệt."));
  }
}
