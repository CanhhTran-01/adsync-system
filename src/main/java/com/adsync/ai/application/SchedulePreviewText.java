package com.adsync.ai.application;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.campaign.domain.Campaign.NameMatch.MatchStatus;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
class SchedulePreviewText implements SchedulePreviewCommentary {
  private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("HH:mm:ss dd/MM/yyyy");

  @Override
  public Flux<String> explainCampaigns(Preview preview) {
    if (preview.campaigns().isEmpty()) {
      return CommentaryText.stream(
          "Chưa xác định được chiến dịch. Hãy chọn chiến dịch cần xếp lịch.");
    }
    var matches = preview.campaigns();
    long found = matches.stream().filter(m -> m.status() == MatchStatus.MATCHED).count();
    long ambiguous = matches.stream().filter(m -> m.status() == MatchStatus.AMBIGUOUS).count();
    String text = "Đã khớp %d/%d chiến dịch.".formatted(found, matches.size());
    if (ambiguous > 0) text += " Có %d tên trùng, hãy chọn đúng chiến dịch.".formatted(ambiguous);
    long missing = matches.size() - found - ambiguous;
    if (missing > 0) text += " Không tìm thấy %d tên, hãy kiểm tra lại.".formatted(missing);
    return CommentaryText.stream(text);
  }

  @Override
  public Flux<String> explainWindow(Preview preview, ZoneId zone) {
    // Hiển thị theo đúng múi giờ đã dùng để hiểu “hôm nay” và “ngày mai”.
    var format = LOCAL.withZone(zone);
    String start = preview.startAt() == null ? "chưa có" : format.format(preview.startAt());
    String end = preview.endAt() == null ? "chưa có" : format.format(preview.endAt());
    String hint =
        preview.startAt() == null || preview.endAt() == null
            ? " Hãy bổ sung thời gian còn thiếu."
            : "";
    String label =
        switch (zone.getId()) {
          case "Asia/Ho_Chi_Minh", "Asia/Saigon" -> "giờ Việt Nam";
          default -> zone.getId();
        };
    return CommentaryText.stream(
        "Bắt đầu %s, kết thúc %s (%s).%s".formatted(start, end, label, hint));
  }
}
