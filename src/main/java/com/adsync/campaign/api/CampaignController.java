package com.adsync.campaign.api;

import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/campaigns")
@RequiredArgsConstructor
class CampaignController {
  private final CampaignService campaigns;

  @PostMapping
  ResponseEntity<CampaignResponse> create(
      @Valid @RequestBody CreateCampaignRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    Campaign campaign = campaigns.create(user, request.toDetails());
    return ResponseEntity.created(URI.create("/api/v1/campaigns/" + campaign.id()))
        .body(CampaignResponse.from(campaign));
  }

  @GetMapping
  CampaignPage list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    var results = campaigns.list(user, pageRequest);
    return new CampaignPage(
        results.map(CampaignResponse::from).getContent(),
        results.getNumber(),
        results.getSize(),
        results.getTotalElements(),
        results.getTotalPages());
  }

  @GetMapping("/{campaignId}")
  CampaignDetailResponse get(
      @PathVariable UUID campaignId, @AuthenticationPrincipal CurrentUser user) {
    var result = campaigns.getWithPlaylistName(user, campaignId);
    var detail = result.detail();
    return new CampaignDetailResponse(
        CampaignResponse.from(detail.campaign()), detail.deviceIds(), result.playlistName());
  }

  @PatchMapping("/{campaignId}")
  CampaignResponse update(
      @PathVariable UUID campaignId,
      @Valid @RequestBody UpdateCampaignRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return CampaignResponse.from(campaigns.update(user, campaignId, request.toChanges()));
  }

  @DeleteMapping("/{campaignId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID campaignId, @AuthenticationPrincipal CurrentUser user) {
    campaigns.delete(user, campaignId);
  }

  @PutMapping("/{campaignId}/devices")
  CampaignDevicesResponse replaceDevices(
      @PathVariable UUID campaignId,
      @Valid @RequestBody ReplaceDevicesRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return new CampaignDevicesResponse(
        campaignId, campaigns.replaceDevices(user, campaignId, request.deviceIds()));
  }

  record ReplaceDevicesRequest(@NotNull List<@NotNull UUID> deviceIds) {}

  record CampaignDevicesResponse(UUID campaignId, List<UUID> deviceIds) {}

  record CampaignPage(
      List<CampaignResponse> items, int page, int size, long totalElements, int totalPages) {}

  record CampaignDetailResponse(
      CampaignResponse campaign, List<UUID> deviceIds, String playlistName) {}

  record CreateCampaignRequest(
      @NotNull UUID playlistId,
      @NotBlank @Size(max = 255) String name,
      String description,
      @NotNull Instant startAt,
      @NotNull Instant endAt,
      @NotNull Integer priority,
      @PositiveOrZero Long targetPlayCount) {
    Details toDetails() {
      return new Details(playlistId, name, description, startAt, endAt, priority, targetPlayCount);
    }
  }

  record CampaignResponse(
      UUID campaignId,
      UUID ownerUserId,
      UUID playlistId,
      String name,
      String description,
      Instant startAt,
      Instant endAt,
      int priority,
      Long targetPlayCount,
      Status status,
      Instant createdAt,
      Instant updatedAt) {
    static CampaignResponse from(Campaign campaign) {
      Details details = campaign.details();
      return new CampaignResponse(
          campaign.id(),
          campaign.ownerUserId(),
          details.playlistId(),
          details.name(),
          details.description(),
          details.startAt(),
          details.endAt(),
          details.priority(),
          details.targetPlayCount(),
          campaign.status(),
          campaign.createdAt(),
          campaign.updatedAt());
    }
  }
}
