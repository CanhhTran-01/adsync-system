package com.adsync.scheduling.application;

import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import java.util.List;

public interface ScheduleSolver {
  SchedulePlan solve(Window window, List<Playback> playbacks);
}
