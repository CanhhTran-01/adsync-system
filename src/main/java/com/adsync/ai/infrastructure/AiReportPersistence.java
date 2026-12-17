package com.adsync.ai.infrastructure;

import com.adsync.identity.application.CurrentUser;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class AiReportPersistence {
  private final JdbcClient jdbc;
  private final ObjectMapper json;

  enum Type {
    OPERATIONS_SUMMARY,
    CAMPAIGN_RECONCILIATION,
    SCHEDULING
  }

  record Header(UUID id, Instant from, Instant to, String title) {}

  record Saved<T>(Header header, T report) {}

  void save(CurrentUser owner, Type type, Header header, Object report) {
    scoped(
            """
        insert into ai_conversations
            (id, user_id, owner_role, report_type, title, period_start_at, period_end_at, report)
        values (:id, :ownerId, :ownerRole, :type, :title, :startAt, :endAt, cast(:report as jsonb))
        """,
            owner,
            type)
        .param("id", header.id())
        .param("title", header.title())
        .param("startAt", header.from().atOffset(ZoneOffset.UTC))
        .param("endAt", header.to().atOffset(ZoneOffset.UTC))
        .param("report", json.writeValueAsString(report))
        .update();
  }

  List<Header> list(CurrentUser owner, Type type, int offset, int limit) {
    return scoped(
            """
        select id, title, period_start_at, period_end_at
        from ai_conversations where user_id = :ownerId and owner_role = :ownerRole and report_type = :type
        order by created_at desc, id desc limit :limit offset :offset
        """,
            owner,
            type)
        .param("limit", limit)
        .param("offset", offset)
        .query((rs, row) -> header(rs))
        .list();
  }

  <T> Optional<Saved<T>> find(CurrentUser owner, Type type, UUID id, Class<T> reportClass) {
    return find(owner, type, id, reportClass, false);
  }

  <T> Optional<Saved<T>> lock(CurrentUser owner, Type type, UUID id, Class<T> reportClass) {
    return find(owner, type, id, reportClass, true);
  }

  private <T> Optional<Saved<T>> find(
      CurrentUser owner, Type type, UUID id, Class<T> reportClass, boolean lock) {
    String sql =
        """
        select id, title, period_start_at, period_end_at, report
        from ai_conversations
        where id = :id and user_id = :ownerId and owner_role = :ownerRole and report_type = :type
        """;
    return scoped(sql + (lock ? " for update" : ""), owner, type)
        .param("id", id)
        .query(
            (rs, row) ->
                new Saved<>(header(rs), json.readValue(rs.getString("report"), reportClass)))
        .optional();
  }

  void update(CurrentUser owner, Type type, UUID id, Object report) {
    scoped(
            """
        update ai_conversations set report = cast(:report as jsonb)
        where id = :id and user_id = :ownerId and owner_role = :ownerRole and report_type = :type
        """,
            owner,
            type)
        .param("id", id)
        .param("report", json.writeValueAsString(report))
        .update();
  }

  boolean delete(CurrentUser owner, Type type, UUID id) {
    return scoped(
                """
        delete from ai_conversations
        where id = :id and user_id = :ownerId and owner_role = :ownerRole and report_type = :type
        """,
                owner,
                type)
            .param("id", id)
            .update()
        == 1;
  }

  private JdbcClient.StatementSpec scoped(String sql, CurrentUser owner, Type type) {
    return jdbc.sql(sql)
        .param("ownerId", owner.id())
        .param("ownerRole", owner.role().name())
        .param("type", type.name());
  }

  private static Header header(ResultSet row) throws SQLException {
    return new Header(
        row.getObject("id", UUID.class),
        row.getObject("period_start_at", OffsetDateTime.class).toInstant(),
        row.getObject("period_end_at", OffsetDateTime.class).toInstant(),
        row.getString("title"));
  }
}
