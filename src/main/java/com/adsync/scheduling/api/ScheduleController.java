package com.adsync.scheduling.api;

import com.adsync.identity.application.CurrentUser;
import com.adsync.scheduling.application.ScheduleApprovalService;
import com.adsync.scheduling.application.ScheduleDraftService;
import com.adsync.scheduling.application.SchedulePublicationService;
import com.adsync.scheduling.application.ScheduleQueryService;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
class ScheduleController {
  private final ScheduleDraftService drafts;
  private final ScheduleQueryService schedules;
  private final ScheduleApprovalService approvals;
  private final SchedulePublicationService publications;

  @PostMapping("/optimize")
  ResponseEntity<ScheduleVersionResponse> optimize(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody OptimizeRequest request) {
    var window = new Window(request.startAt(), request.endAt());
    var result = drafts.createDraft(user, request.campaignIds(), window);
    return ResponseEntity.status(HttpStatus.CREATED).body(ScheduleVersionResponse.from(result));
  }

  @GetMapping
  SchedulePageResponse list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    return SchedulePageResponse.from(schedules.list(user, request));
  }

  @GetMapping("/{scheduleVersionId}")
  ScheduleVersionResponse get(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID scheduleVersionId) {
    return ScheduleVersionResponse.from(schedules.get(user, scheduleVersionId));
  }

  @PostMapping("/{scheduleVersionId}/approve")
  ApprovalResponse approve(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID scheduleVersionId) {
    var approved = approvals.approve(user, scheduleVersionId);
    return new ApprovalResponse(approved.id(), approved.status(), approved.approvedAt());
  }

  @PostMapping("/{scheduleVersionId}/publish")
  @ResponseStatus(HttpStatus.ACCEPTED)
  SchedulePublicationResponse publish(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID scheduleVersionId,
      @Valid @RequestBody PublishRequest request) {
    return SchedulePublicationResponse.from(
        publications.publish(user, scheduleVersionId, request.confirmed()));
  }

  record OptimizeRequest(
      @NotEmpty List<@NotNull UUID> campaignIds,
      @NotNull Instant startAt,
      @NotNull Instant endAt) {}

  record ApprovalResponse(UUID scheduleVersionId, Status status, Instant approvedAt) {}

  record PublishRequest(@NotNull @AssertTrue Boolean confirmed) {}
}
