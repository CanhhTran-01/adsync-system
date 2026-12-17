package com.adsync.device.infrastructure;

import com.adsync.device.application.DeviceOperationsMetrics;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class DeviceOperationsPersistence implements DeviceOperationsMetrics {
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
        from device_commands c join devices d on d.id = c.device_id
        where c.command_type = 'PUBLISH_SCHEDULE' and c.created_at >= :from and c.created_at < :to
        """;
    return within(scoped(sql, operatorId, "and"), from, to)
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
        from playback_logs p join devices d on d.id = p.device_id
        where p.started_at >= :from and p.started_at < :to
        """;
    return within(scoped(sql, operatorId, "and"), from, to)
        .query(
            (rs, row) ->
                new PlaybackCounts(
                    rs.getLong("recorded"),
                    rs.getLong("completed"),
                    rs.getLong("reporting_devices")))
        .single();
  }

  private JdbcClient.StatementSpec scoped(String sql, UUID operatorId, String conjunction) {
    if (operatorId == null) {
      return jdbc.sql(sql);
    }
    return jdbc.sql(sql + conjunction + " d.operator_user_id = :operatorId")
        .param("operatorId", operatorId);
  }

  private static JdbcClient.StatementSpec within(
      JdbcClient.StatementSpec query, Instant from, Instant to) {
    return query
        .param("from", from.atOffset(ZoneOffset.UTC))
        .param("to", to.atOffset(ZoneOffset.UTC));
  }
}
