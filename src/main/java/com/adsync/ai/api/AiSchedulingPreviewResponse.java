package com.adsync.ai.api;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import com.adsync.campaign.domain.Campaign.NameMatch.MatchStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record AiSchedulingPreviewResponse(
    List<CampaignMatch> campaigns, Instant startAt, Instant endAt, boolean needsClarification) {
  static AiSchedulingPreviewResponse from(Preview preview) {
    return new AiSchedulingPreviewResponse(
        preview.campaigns().stream().map(CampaignMatch::from).toList(),
        preview.startAt(),
        preview.endAt(),
        preview.needsClarification());
  }

  record CampaignMatch(
      String requestedName, MatchStatus status, List<CampaignCandidate> candidates) {
    private static CampaignMatch from(NameMatch match) {
      return new CampaignMatch(
          match.requestedName(),
          match.status(),
          match.candidates().stream().map(CampaignCandidate::from).toList());
    }
  }

  record CampaignCandidate(UUID campaignId, String name, Instant startAt, Instant endAt) {
    private static CampaignCandidate from(Candidate candidate) {
      return new CampaignCandidate(
          candidate.id(), candidate.name(), candidate.startAt(), candidate.endAt());
    }
  }
}
