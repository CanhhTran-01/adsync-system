package com.adsync.ai.application;

import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiSchedulingSessions {
  void save(CurrentUser user, AiSchedulingSession session);

  List<AiSchedulingSession.Entry> list(CurrentUser user, int offset, int limit);

  Optional<AiSchedulingSession> find(CurrentUser user, UUID id);

  Optional<AiSchedulingSession> lock(CurrentUser user, UUID id);

  void update(CurrentUser user, UUID id, AiSchedulingSession.Report report);

  boolean delete(CurrentUser user, UUID id);
}
