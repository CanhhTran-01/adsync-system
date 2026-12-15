package com.adsync.campaign.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.campaign.api.CampaignController.CampaignDevicesResponse;
import com.adsync.campaign.api.CampaignController.CampaignResponse;
import com.adsync.campaign.api.CampaignController.CreateCampaignRequest;
import com.adsync.campaign.api.CampaignController.ReplaceDevicesRequest;
import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import jakarta.validation.Validation;
import java.net.URI;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CampaignControllerTest {
  @Test
  void returnsCreatedCampaignWithOwnerAndLocation() {
    var service = mock(CampaignService.class);
    var controller = new CampaignController(service);
    var user = new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
    UUID playlistId = UUID.randomUUID();
    UUID campaignId = UUID.randomUUID();
    Instant now = Instant.parse("2026-12-15T10:00:00Z");
    Instant startAt = now.plusSeconds(3600);
    Instant endAt = startAt.plusSeconds(1800);
    var request = new CreateCampaignRequest(playlistId, "Demo", null, startAt, endAt, 5, null);
    var details = new Details(playlistId, "Demo", null, startAt, endAt, 5, null);
    when(service.create(user, details))
        .thenReturn(new Campaign(campaignId, user.id(), details, Status.DRAFT, now, now));

    var response = controller.create(request, user);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getHeaders().getLocation())
        .isEqualTo(URI.create("/api/v1/campaigns/" + campaignId));
    assertThat(response.getBody())
        .isEqualTo(
            new CampaignResponse(
                campaignId,
                user.id(),
                playlistId,
                "Demo",
                null,
                startAt,
                endAt,
                5,
                null,
                Status.DRAFT,
                now,
                now));
  }

  @Test
  void validatesRequiredFieldsAndTargetPlayCount() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      var invalid = new CreateCampaignRequest(null, " ", null, null, null, null, -1L);
      Instant startAt = Instant.parse("2026-12-16T10:00:00Z");
      var valid =
          new CreateCampaignRequest(
              UUID.randomUUID(), "Demo", null, startAt, startAt.plusSeconds(3600), 0, null);

      assertThat(validator.validate(invalid))
          .extracting(violation -> violation.getPropertyPath().toString())
          .containsExactlyInAnyOrder(
              "playlistId", "name", "startAt", "endAt", "priority", "targetPlayCount");
      assertThat(validator.validate(valid)).isEmpty();
    }
  }

  @Test
  void returnsTheDeviceIdsSavedForTheCampaign() {
    var service = mock(CampaignService.class);
    var controller = new CampaignController(service);
    var user = new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
    UUID campaignId = UUID.randomUUID();
    UUID deviceId = UUID.randomUUID();
    var requestedIds = List.of(deviceId, deviceId);
    when(service.replaceDevices(user, campaignId, requestedIds)).thenReturn(List.of(deviceId));

    var response =
        controller.replaceDevices(campaignId, new ReplaceDevicesRequest(requestedIds), user);

    assertThat(response).isEqualTo(new CampaignDevicesResponse(campaignId, List.of(deviceId)));
  }

  @Test
  void requiresADeviceIdListButAllowsItToBeEmpty() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      assertThat(validator.validate(new ReplaceDevicesRequest(null))).hasSize(1);
      assertThat(validator.validate(new ReplaceDevicesRequest(Collections.singletonList(null))))
          .hasSize(1);
      assertThat(validator.validate(new ReplaceDevicesRequest(List.of()))).isEmpty();
    }
  }
}
