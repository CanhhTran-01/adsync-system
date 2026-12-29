package com.adsync.ai.infrastructure;

import com.adsync.ai.application.CampaignReconciliation.Actual;
import com.adsync.ai.application.CampaignReconciliation.Planned;
import com.adsync.ai.application.CampaignReconciliation.Step;
import com.adsync.ai.application.CampaignReconciliationCommentary;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
@RequiredArgsConstructor
class ChatCampaignReconciliationCommentary implements CampaignReconciliationCommentary {
  private final ReportAdvice advice;

  @Override
  public Flux<String> explain(Step step, Object evidence, String note) {
    return switch (step) {
      case TARGET -> {
        var goal = ((Goal) evidence).playTarget();
        yield advice.explain(
            goal == null
                ? "Chiến dịch chưa đặt mục tiêu lượt phát."
                : "Mục tiêu cho cả chiến dịch là " + goal + " lượt phát.",
            note,
            List.of(
                "Kỳ báo cáo có thể ngắn hơn thời gian chạy chiến dịch.",
                "Kiểm tra thời gian hiệu lực trước khi so sánh với kết quả trong kỳ."));
      }
      case PLANNED -> {
        var plan = (Planned) evidence;
        yield advice.explain(
            "Có %d lượt dự kiến trong kỳ trên %d thiết bị theo lịch đã xác nhận."
                    .formatted(plan.planned(), plan.devicesWithPlays())
                + missing(plan.targetDevicesWithoutFullEvidence()),
            note,
            List.of(
                "Chỉ lịch đã được thiết bị xác nhận mới được tính.",
                "Kiểm tra lệnh gửi lịch và thời điểm nhận xác nhận trên từng thiết bị."));
      }
      case COMPLETED -> {
        var actual = (Actual) evidence;
        String gap =
            actual.remaining() == null
                ? "Chưa có mục tiêu để tính số lượt còn thiếu."
                : "Còn thiếu " + actual.remaining() + " lượt so với mục tiêu.";
        yield advice.explain(
            "Đã ghi nhận %d lượt hoàn tất trong kỳ, %d lượt trong thời gian chạy chiến dịch. %s"
                .formatted(actual.completed(), actual.completedTowardTarget(), gap),
            note,
            List.of(
                "Thiết bị ngoại tuyến có thể đồng bộ thêm nhật ký sau.",
                "Chỉ lượt hoàn tất mới được tính vào mục tiêu."));
      }
      case DIFFERENCES -> {
        var totals = (Comparison) evidence;
        yield advice.explain(
            "Chênh lệch trong kỳ trên %d thiết bị là %+d lượt (hoàn tất trừ dự kiến)."
                    .formatted(totals.devices(), totals.completed() - totals.planned())
                + missing(totals.incomplete()),
            note,
            List.of(
                "Đối chiếu từng thiết bị vì các chênh lệch có thể bù trừ nhau.",
                "Kiểm tra cả xác nhận lịch và nhật ký trong cùng kỳ."));
      }
    };
  }

  private static String missing(long count) {
    return count > 0
        ? " Có %d thiết bị đích thiếu bằng chứng lịch cho toàn kỳ.".formatted(count)
        : "";
  }
}
