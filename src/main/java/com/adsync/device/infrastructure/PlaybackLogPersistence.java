package com.adsync.device.infrastructure;

import com.adsync.device.application.PlaybackLogQueryService.CompletedByDevice;
import com.adsync.device.application.PlaybackLogs;
import com.adsync.device.domain.PlaybackEvent;
import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class PlaybackLogPersistence implements PlaybackLogs {
  private static final Instant FIRST_DATABASE_TIMESTAMP = Instant.parse("-4713-11-24T00:00:00Z");
  private static final Instant LAST_DATABASE_TIMESTAMP =
      Instant.parse("+294276-12-31T23:59:59.999999Z");

  private final JdbcClient jdbc;

  @Override
  public boolean insertIfAbsent(UUID deviceId, PlaybackEvent event) {
    return jdbc.sql(
                """
            insert into playback_logs
                (id, device_id, event_id, media_asset_id, campaign_id, schedule_entry_id,
                 started_at, ended_at, result, assignment_version)
            values (:id, :deviceId, :eventId, :mediaId, :campaignId, :scheduleEntryId,
                    :startedAt, :endedAt, :result, :assignmentVersion)
            on conflict (device_id, event_id) do nothing
            """)
            .param("id", UUID.randomUUID())
            .param("deviceId", deviceId)
            .param("eventId", event.eventId())
            .param("mediaId", event.mediaId(), Types.OTHER)
            .param("campaignId", event.campaignId(), Types.OTHER)
            .param("scheduleEntryId", event.scheduleEntryId(), Types.OTHER)
            .param("startedAt", event.startedAt().atOffset(ZoneOffset.UTC))
            .param("endedAt", event.endedAt().atOffset(ZoneOffset.UTC))
            .param("result", event.result())
            .param("assignmentVersion", event.assignmentVersion())
            .update()
        == 1;
  }

  @Override
  public Page<Log> findAll(Filter filter, Pageable page) {
    return find(filter, page, null);
  }

  @Override
  public Page<Log> findForOperator(UUID operatorId, Filter filter, Pageable page) {
    return find(filter, page, Objects.requireNonNull(operatorId));
  }

  @Override
  public List<CompletedByDevice> countCompletedForCampaign(
      UUID operatorId,
      UUID campaignId,
      Instant from,
      Instant to,
      Instant goalFrom,
      Instant goalTo) {
    return jdbc.sql(
            """
        select l.device_id, d.name,
               count(*) filter (where l.started_at >= :fromAt and l.started_at < :toAt) as in_period,
               count(*) filter (where l.started_at >= :goalFrom and l.started_at < :goalTo) as toward_target
        from playback_logs l join devices d on d.id = l.device_id
        where d.operator_user_id = :operatorId and l.campaign_id = :campaignId and l.result = 'COMPLETED'
          and l.assignment_version = d.assignment_version
          and ((l.started_at >= :fromAt and l.started_at < :toAt)
            or (l.started_at >= :goalFrom and l.started_at < :goalTo))
        group by l.device_id, d.name
        """)
        .param("operatorId", operatorId)
        .param("campaignId", campaignId)
        .param("fromAt", timestampBound(from))
        .param("toAt", timestampBound(to))
        .param("goalFrom", timestampBound(goalFrom))
        .param("goalTo", timestampBound(goalTo))
        .query(
            (rs, row) ->
                new CompletedByDevice(
                    rs.getObject("device_id", UUID.class),
                    rs.getString("name"),
                    rs.getLong("in_period"),
                    rs.getLong("toward_target")))
        .list();
  }

  private Page<Log> find(Filter filter, Pageable page, UUID operatorId) {
    var conditions = new StringBuilder(" from playback_logs l where true\n");
    var parameters = new HashMap<String, Object>();
    if (operatorId != null) {
      // Dùng cùng điều kiện phân quyền cho nội dung và tổng số bản ghi.
      conditions.append(
          """
          and exists (
              select 1 from devices d
              where d.id = l.device_id and d.operator_user_id = :operatorId
                and d.assignment_version = l.assignment_version
          )
          """);
      parameters.put("operatorId", operatorId);
    }
    if (filter.deviceId() != null) {
      conditions.append(" and l.device_id = :deviceId\n");
      parameters.put("deviceId", filter.deviceId());
    }
    if (filter.from() != null) {
      conditions.append(" and l.started_at >= :fromTime\n");
      parameters.put("fromTime", timestampBound(filter.from()));
    }
    if (filter.to() != null) {
      conditions.append(" and l.started_at < :toTime\n");
      parameters.put("toTime", timestampBound(filter.to()));
    }

    var content =
        jdbc.sql(
                """
            select l.id, l.device_id, l.event_id, l.media_asset_id, l.campaign_id,
                            l.schedule_entry_id, l.started_at, l.ended_at, l.result, l.received_at,
                            l.assignment_version
            """
                    + conditions
                    + " order by l.started_at desc, l.id desc limit :size offset :offset")
            .params(parameters)
            .param("size", page.getPageSize())
            .param("offset", page.getOffset())
            .query((rs, row) -> toLog(rs))
            .list();
    return PageableExecutionUtils.getPage(
        content,
        page,
        () ->
            jdbc.sql("select count(*)" + conditions).params(parameters).query(Long.class).single());
  }

  private static OffsetDateTime timestampBound(Instant value) {
    if (value.isBefore(FIRST_DATABASE_TIMESTAMP)) {
      return OffsetDateTime.MIN;
    }
    if (value.isAfter(LAST_DATABASE_TIMESTAMP)) {
      return OffsetDateTime.MAX;
    }
    // Làm tròn lên để cả mốc từ và mốc đến giữ đúng ý nghĩa ở độ chính xác microsecond.
    Instant micros = value.truncatedTo(ChronoUnit.MICROS);
    return (micros.equals(value) ? micros : micros.plus(1, ChronoUnit.MICROS))
        .atOffset(ZoneOffset.UTC);
  }

  private static Log toLog(ResultSet row) throws SQLException {
    var event =
        new PlaybackEvent(
            row.getObject("event_id", UUID.class),
            row.getObject("media_asset_id", UUID.class),
            row.getObject("campaign_id", UUID.class),
            row.getObject("schedule_entry_id", UUID.class),
            row.getObject("started_at", OffsetDateTime.class).toInstant(),
            row.getObject("ended_at", OffsetDateTime.class).toInstant(),
            row.getString("result"),
            row.getInt("assignment_version"));
    return new Log(
        row.getObject("id", UUID.class),
        row.getObject("device_id", UUID.class),
        event,
        row.getObject("received_at", OffsetDateTime.class).toInstant());
  }
}
