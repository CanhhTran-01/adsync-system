package com.adsync.scheduling.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ScheduleQueryService {
  private final ScheduleQueries schedules;

  @Transactional(readOnly = true)
  public Page<ScheduleVersion> list(CurrentUser user, Pageable page) {
    requireUser(user);
    return schedules.listForOwner(user.id(), page);
  }

  @Transactional(readOnly = true)
  public Detail get(CurrentUser user, UUID versionId) {
    requireUser(user);
    return schedules
        .findOwnedDetail(versionId, user.id())
        .orElseThrow(() -> new AppException(ErrorCode.SCHEDULE_NOT_FOUND));
  }

  private static void requireUser(CurrentUser user) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
  }
}
