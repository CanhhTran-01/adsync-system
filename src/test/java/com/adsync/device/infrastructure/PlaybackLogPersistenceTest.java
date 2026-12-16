package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.MappedQuerySpec;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;

@ExtendWith(MockitoExtension.class)
class PlaybackLogPersistenceTest {
  private final JdbcClient jdbc = mock(JdbcClient.class);
  private final StatementSpec rows = mock(StatementSpec.class, RETURNS_SELF);
  private final StatementSpec count = mock(StatementSpec.class, RETURNS_SELF);
  private final PlaybackLogPersistence persistence = new PlaybackLogPersistence(jdbc);
  private final PageRequest page = PageRequest.of(3, 2);
  @Mock private MappedQuerySpec<Log> dataRows;
  @Mock private MappedQuerySpec<Long> countRow;

  @BeforeEach
  void returnsAnEmptyPageWithAnExistingTotal() {
    when(jdbc.sql(contains("select l.id"))).thenReturn(rows);
    when(jdbc.sql(startsWith("select count(*)"))).thenReturn(count);
    when(rows.query(ArgumentMatchers.<RowMapper<Log>>any())).thenReturn(dataRows);
    when(dataRows.list()).thenReturn(List.of());
    when(count.query(Long.class)).thenReturn(countRow);
    when(countRow.single()).thenReturn(5L);
  }

  @Test
  void usesTheSameOwnershipAndFiltersForBothQueriesEvenWhenThePageIsEmpty() {
    var operatorId = UUID.randomUUID();
    var deviceId = UUID.randomUUID();
    var from = Instant.parse("2026-12-16T10:00:00.000000001Z");
    var to = Instant.parse("2026-12-16T11:00:00Z");

    var result = persistence.findForOperator(operatorId, new Filter(deviceId, from, to), page);

    var queries = ArgumentCaptor.forClass(String.class);
    verify(jdbc, times(2)).sql(queries.capture());
    String pageSql = queries.getAllValues().get(0);
    String countSql = queries.getAllValues().get(1);
    String scope = countSql.substring("select count(*)".length());
    assertThat(scope)
        .contains("d.id = l.device_id and d.operator_user_id = :operatorId")
        .contains("l.device_id = :deviceId")
        .contains("l.started_at >= :fromTime")
        .contains("l.started_at < :toTime");
    assertThat(pageSql)
        .endsWith(scope + " order by l.started_at desc, l.id desc limit :size offset :offset");

    var parameters =
        Map.of(
            "operatorId",
            operatorId,
            "deviceId",
            deviceId,
            "fromTime",
            OffsetDateTime.parse("2026-12-16T10:00:00.000001Z"),
            "toTime",
            OffsetDateTime.parse("2026-12-16T11:00:00Z"));
    verify(rows).params(parameters);
    verify(count).params(parameters);
    verify(rows).param("size", 2);
    verify(rows).param("offset", 6L);
    assertThat(result.getContent()).isEmpty();
    assertThat(result.getTotalElements()).isEqualTo(5);
    assertThat(result.getTotalPages()).isEqualTo(3);
  }

  @Test
  void bindsFiniteJavaValuesOutsideTheDatabaseRangeAsUnboundedTimestampsForAnAdministrator() {
    persistence.findAll(new Filter(null, Instant.MIN, Instant.MAX), page);

    var queries = ArgumentCaptor.forClass(String.class);
    verify(jdbc, times(2)).sql(queries.capture());
    assertThat(queries.getAllValues())
        .allSatisfy(sql -> assertThat(sql).doesNotContain("operator_user_id", ":deviceId"));
    var parameters = Map.of("fromTime", OffsetDateTime.MIN, "toTime", OffsetDateTime.MAX);
    verify(rows).params(parameters);
    verify(count).params(parameters);
  }
}
