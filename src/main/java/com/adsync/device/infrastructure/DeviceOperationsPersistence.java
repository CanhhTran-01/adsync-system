package com.adsync.device.infrastructure;

import com.adsync.device.application.DeviceOperationsMetrics;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.DeviceStatus;
import com.adsync.device.application.DeviceOperationsService.PlaybackActivity;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAck;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class DeviceOperationsPersistence implements DeviceOperationsMetrics {
  private static final String SCHEDULE_COMMANDS =
      """
      from device_commands c join devices d on d.id = c.device_id
      where c.command_type = 'PUBLISH_SCHEDULE' and c.created_at >= :from and c.created_at < :to
      """;
  private static final String PLAYBACK =
      """
      from playback_logs p join devices d on d.id = p.device_id
      where p.started_at >= :from and p.started_at < :to
      """;

  private final JdbcClient jdbc;

  @Override
  public DeviceCounts countDevices(UUID operatorId, Instant onlineAfter) {
    String sql =
        """
        select count(*) as total,
               count(*) filter (where d.last_seen_at > :onlineAfter) as online
        from devices d
        """;
    return scoped(sql, operatorId, "where")
        .param("onlineAfter", onlineAfter.atOffset(ZoneOffset.UTC))
        .query(
            (rs, row) -> {
              long total = rs.getLong("total");
              long online = rs.getLong("online");
              return new DeviceCounts(total, online, total - online);
            })
        .single();
  }

  @Override
  public ScheduleAckCounts countScheduleAcks(UUID operatorId, Instant from, Instant to) {
    // Đếm trạng thái hiện tại của các lệnh gửi lịch được tạo trong khoảng báo cáo.
    String sql =
        """
        select count(*) as total,
               count(*) filter (where c.status = 'ACKNOWLEDGED') as acknowledged,
               count(*) filter (where c.status in ('PENDING', 'SENT')) as awaiting_ack,
               count(*) filter (where c.status = 'FAILED') as failed,
               count(*) filter (where c.status = 'EXPIRED') as expired
        """
            + SCHEDULE_COMMANDS;
    return within(scopedActivity(sql, operatorId, "c", ""), from, to)
        .query(
            (rs, row) ->
                new ScheduleAckCounts(
                    rs.getLong("total"),
                    rs.getLong("acknowledged"),
                    rs.getLong("awaiting_ack"),
                    rs.getLong("failed"),
                    rs.getLong("expired")))
        .single();
  }

  @Override
  public PlaybackCounts countPlayback(UUID operatorId, Instant from, Instant to) {
    String sql =
        """
        select count(*) as recorded,
               count(*) filter (where p.result = 'COMPLETED') as completed,
               count(distinct p.device_id) as reporting_devices
        """
            + PLAYBACK;
    return within(scopedActivity(sql, operatorId, "p", ""), from, to)
        .query(
            (rs, row) ->
                new PlaybackCounts(
                    rs.getLong("recorded"),
                    rs.getLong("completed"),
                    rs.getLong("reporting_devices")))
        .single();
  }

  @Override
  public List<DeviceStatus> findDevices(UUID operatorId, Instant onlineAfter, int limit) {
    String sql =
        """
        select d.id, d.name, d.device_code, d.last_seen_at,
               d.last_seen_at > :onlineAfter as online
        from devices d
        """;
    return scoped(sql, operatorId, "where", "order by d.name, d.id limit :limit")
        .param("onlineAfter", onlineAfter.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .query(
            (rs, row) ->
                new DeviceStatus(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("device_code"),
                    rs.getBoolean("online"),
                    instant(rs, "last_seen_at")))
        .list();
  }

  @Override
  public List<ScheduleAck> findScheduleAcks(UUID operatorId, Instant from, Instant to, int limit) {
    String sql =
        "select c.id, d.name, c.status, c.created_at, c.acknowledged_at\n" + SCHEDULE_COMMANDS;
    return within(
            scopedActivity(
                sql, operatorId, "c", "order by c.created_at desc, c.id desc limit :limit"),
            from,
            to)
        .param("limit", limit)
        .query(
            (rs, row) ->
                new ScheduleAck(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("status"),
                    instant(rs, "created_at"),
                    instant(rs, "acknowledged_at")))
        .list();
  }

  @Override
  public List<PlaybackActivity> findPlayback(UUID operatorId, Instant from, Instant to, int limit) {
    String sql = "select p.id, d.name, p.started_at, p.ended_at, p.result\n" + PLAYBACK;
    return within(
            scopedActivity(
                sql, operatorId, "p", "order by p.started_at desc, p.id desc limit :limit"),
            from,
            to)
        .param("limit", limit)
        .query(
            (rs, row) ->
                new PlaybackActivity(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    instant(rs, "started_at"),
                    instant(rs, "ended_at"),
                    rs.getString("result")))
        .list();
  }

  private JdbcClient.StatementSpec scoped(String sql, UUID operatorId, String conjunction) {
    return scoped(sql, operatorId, conjunction, "");
  }

  private JdbcClient.StatementSpec scopedActivity(
      String sql, UUID operatorId, String alias, String suffix) {
    return operatorId == null
        ? jdbc.sql(sql + suffix)
        : scoped(
            sql,
            operatorId,
            "and",
            "and d.assignment_version = " + alias + ".assignment_version\n" + suffix);
  }

  private JdbcClient.StatementSpec scoped(
      String sql, UUID operatorId, String conjunction, String suffix) {
    if (operatorId == null) {
      return jdbc.sql(sql + suffix);
    }
    return jdbc.sql(sql + conjunction + " d.operator_user_id = :operatorId\n" + suffix)
        .param("operatorId", operatorId);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    var time = rs.getObject(column, OffsetDateTime.class);
    return time == null ? null : time.toInstant();
  }

  private static JdbcClient.StatementSpec within(
      JdbcClient.StatementSpec query, Instant from, Instant to) {
    return query
        .param("from", from.atOffset(ZoneOffset.UTC))
        .param("to", to.atOffset(ZoneOffset.UTC));
  }
}
