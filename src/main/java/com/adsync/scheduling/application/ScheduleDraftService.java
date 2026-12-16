package com.adsync.scheduling.application;

import com.adsync.identity.application.CurrentUser;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ScheduleDraftService {
  private final ScheduleOptimizationService optimization;
  private final ScheduleDrafts drafts;

  public Result createDraft(CurrentUser user, List<UUID> campaignIds, Window window) {
    // Hoàn tất tối ưu trước khi mở giao dịch lưu phiên bản và các lượt đã xếp.
    var plan = optimization.optimize(user, campaignIds, window);
    var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    Detail draft = drafts.create(user.id(), now, plan.score(), plan.entries());
    return new Result(draft, plan.unassigned());
  }

  public record Result(Detail draft, List<Playback> unassigned) {
    public Result {
      unassigned = List.copyOf(unassigned);
    }
  }
}
