package com.adsync.ai.infrastructure;

import com.adsync.ai.application.OperationsSummary.Facts;
import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.ai.application.OperationsSummaryCommentary;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
@RequiredArgsConstructor
class ChatOperationsSummaryCommentary implements OperationsSummaryCommentary {
  private static final String CHECK_DEVICES =
      "Đối chiếu lần liên lạc gần nhất để kiểm tra kết nối.";
  private static final String CHECK_ACK = "Xác nhận nhận lịch chỉ cho biết thiết bị đã nhận lịch.";
  private static final String CHECK_LOGS = "Mở nhật ký phát để kiểm tra kết quả từng lượt.";
  private final ReportAdvice advice;

  @Override
  public Flux<String> explain(Step step, Object facts, String note) {
    return switch (step) {
      case DEVICES ->
          advice.explain(
              devices((DeviceCounts) facts),
              note,
              List.of(CHECK_DEVICES, "Trạng thái thiết bị phản ánh thời điểm lập báo cáo."));
      case ACKNOWLEDGEMENTS ->
          advice.explain(
              acks((ScheduleAckCounts) facts),
              note,
              List.of(CHECK_ACK, "Mở chi tiết lệnh để kiểm tra thiết bị và thời điểm xác nhận."));
      case PLAYBACK ->
          advice.explain(
              playback((PlaybackCounts) facts),
              note,
              List.of(
                  CHECK_LOGS, "Thiết bị ngoại tuyến có thể gửi thêm nhật ký sau khi kết nối lại."));
      case SUMMARY -> {
        var all = (Facts) facts;
        yield advice.explain(
            String.join(
                " ",
                devices(all.devices()),
                acks(all.acknowledgements()),
                playback(all.playback())),
            note,
            List.of(CHECK_LOGS, CHECK_ACK, CHECK_DEVICES));
      }
    };
  }

  private static String devices(DeviceCounts counts) {
    if (counts.total() == 0) return "Chưa có thiết bị.";
    return "Hiện có %d/%d thiết bị trực tuyến và %d thiết bị ngoại tuyến."
        .formatted(counts.online(), counts.total(), counts.offline());
  }

  private static String acks(ScheduleAckCounts counts) {
    if (counts.total() == 0) return "Chưa có lệnh gửi lịch trong 24 giờ qua.";
    return ("Trong 24 giờ qua, %d/%d lệnh gửi lịch đã được xác nhận, "
            + "%d đang chờ, %d thất bại và %d hết hạn.")
        .formatted(
            counts.acknowledged(),
            counts.total(),
            counts.awaitingAck(),
            counts.failed(),
            counts.expired());
  }

  private static String playback(PlaybackCounts counts) {
    if (counts.recorded() == 0) return "Chưa ghi nhận lượt phát trong 24 giờ qua.";
    return "Trong 24 giờ qua, %d/%d lượt phát ghi nhận từ %d thiết bị đã hoàn tất."
        .formatted(counts.completed(), counts.recorded(), counts.reportingDevices());
  }
}
