package com.adsync.device.infrastructure;

import com.adsync.device.application.DeviceScheduleEvidence.DevicePlan;
import com.adsync.device.application.DeviceScheduleEvidence.Plans;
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
class DeviceScheduleEvidencePersistence implements Plans {
  private final JdbcClient jdbc;

  @Override
  public List<DevicePlan> countForOperator(
      UUID operatorId, UUID campaignId, Instant from, Instant to) {
    // ACK đến muộn cho lệnh cũ không thể đưa lịch đã bị thay thế trở lại hiệu lực.
    // Mỗi lượt được đếm theo startAt trong khoảng lệnh chứa lượt đó còn hiệu lực.
    return jdbc.sql(
            """
        with assigned as (
          select id, name, assignment_version from devices where operator_user_id = :operatorId
        ), acknowledged as (
          select c.device_id, c.acknowledged_at, c.payload,
                 row_number() over (partition by c.device_id order by c.created_at, c.id) as issued_order
          from device_commands c join assigned d
            on d.id = c.device_id and d.assignment_version = c.assignment_version
          where c.command_type = 'PUBLISH_SCHEDULE' and c.status = 'ACKNOWLEDGED'
            and c.acknowledged_at < :toAt
        ), observed as (
          select a.*, max(a.issued_order) over (
            partition by a.device_id order by a.acknowledged_at range unbounded preceding) as active_order
          from acknowledged a
        ), effective as (
          select a.*, lead(a.acknowledged_at, 1, cast(:toAt as timestamptz)) over (
            partition by a.device_id order by a.acknowledged_at) as until_at
          from observed a where a.issued_order = a.active_order
        ), counts as (
          select e.device_id, min(e.acknowledged_at) as evidence_from,
                 count(*) filter (where slot is not null) as planned
          from effective e
          left join lateral (
            select entry as slot from jsonb_array_elements(e.payload -> 'entries') as entry
            where e.until_at > :fromAt and entry ->> 'campaignId' = :campaignId
              and cast(entry ->> 'startAt' as timestamptz) >= greatest(e.acknowledged_at, :fromAt)
              and cast(entry ->> 'startAt' as timestamptz) < e.until_at
          ) eligible on true
          group by e.device_id
        )
        select d.id, d.name, coalesce(c.planned, 0) as planned, c.evidence_from
        from assigned d left join counts c on c.device_id = d.id
        order by d.name, d.id
        """)
        .param("operatorId", operatorId)
        .param("campaignId", campaignId.toString())
        .param("fromAt", from.atOffset(ZoneOffset.UTC))
        .param("toAt", to.atOffset(ZoneOffset.UTC))
        .query(
            (rs, row) -> {
              OffsetDateTime evidence = rs.getObject("evidence_from", OffsetDateTime.class);
              return new DevicePlan(
                  rs.getObject("id", UUID.class),
                  rs.getString("name"),
                  rs.getLong("planned"),
                  evidence == null ? null : evidence.toInstant());
            })
        .list();
  }
}
