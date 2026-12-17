package com.adsync.ai.infrastructure;

import static com.adsync.ai.infrastructure.AiReportPersistence.Type.SCHEDULING;

import com.adsync.ai.application.AiSchedulingSession;
import com.adsync.ai.application.AiSchedulingSession.Entry;
import com.adsync.ai.application.AiSchedulingSession.Report;
import com.adsync.ai.application.AiSchedulingSession.Window;
import com.adsync.ai.application.AiSchedulingSessions;
import com.adsync.ai.infrastructure.AiReportPersistence.Header;
import com.adsync.ai.infrastructure.AiReportPersistence.Saved;
import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class AiSchedulingPersistence implements AiSchedulingSessions {
  private final AiReportPersistence reports;

  @Override
  public void save(CurrentUser user, AiSchedulingSession session) {
    var window = session.window();
    reports.save(
        user,
        SCHEDULING,
        new Header(session.id(), window.from(), window.to(), null),
        session.report());
  }

  @Override
  public List<Entry> list(CurrentUser user, int offset, int limit) {
    return reports.list(user, SCHEDULING, offset, limit).stream()
        .map(header -> new Entry(header.id(), window(header)))
        .toList();
  }

  @Override
  public Optional<AiSchedulingSession> find(CurrentUser user, UUID id) {
    return reports.find(user, SCHEDULING, id, Report.class).map(AiSchedulingPersistence::session);
  }

  @Override
  public Optional<AiSchedulingSession> lock(CurrentUser user, UUID id) {
    return reports.lock(user, SCHEDULING, id, Report.class).map(AiSchedulingPersistence::session);
  }

  @Override
  public void update(CurrentUser user, UUID id, Report report) {
    reports.update(user, SCHEDULING, id, report);
  }

  @Override
  public boolean delete(CurrentUser user, UUID id) {
    return reports.delete(user, SCHEDULING, id);
  }

  private static AiSchedulingSession session(Saved<Report> saved) {
    return new AiSchedulingSession(saved.header().id(), window(saved.header()), saved.report());
  }

  private static Window window(Header header) {
    return new Window(header.from(), header.to());
  }
}
