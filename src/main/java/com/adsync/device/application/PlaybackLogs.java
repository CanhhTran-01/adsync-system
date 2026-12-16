package com.adsync.device.application;

import com.adsync.device.domain.PlaybackEvent;
import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PlaybackLogs {
  boolean insertIfAbsent(UUID deviceId, PlaybackEvent event);

  Page<Log> findAll(Filter filter, Pageable page);

  Page<Log> findForOperator(UUID operatorId, Filter filter, Pageable page);
}
