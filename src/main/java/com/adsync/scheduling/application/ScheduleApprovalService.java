package com.adsync.scheduling.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ScheduleApprovalService {
  private final ScheduleLifecycle lifecycle;

  @Transactional
  public ScheduleVersion approve(CurrentUser user, UUID versionId) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }

    var version =
        lifecycle
            .findOwnedForUpdate(versionId, user.id())
            .orElseThrow(() -> new AppException(ErrorCode.SCHEDULE_NOT_FOUND));
    // Lượt gửi lại giữ thời điểm duyệt của giao dịch thành công đầu tiên.
    if (version.status() == Status.APPROVED) {
      return version;
    }
    if (version.status() != Status.DRAFT) {
      throw new AppException(ErrorCode.SCHEDULE_NOT_DRAFT);
    }

    var approved = version.approved(Instant.now().truncatedTo(ChronoUnit.MICROS));
    lifecycle.save(approved);
    return approved;
  }
}
