package com.adsync.ai.application;

import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.NameMatch.MatchStatus;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AiSchedulingPreviewService {
  private final ScheduleRequestParser parser;
  private final CampaignService campaigns;

  public Preview preview(CurrentUser user, String request, ZonedDateTime referenceTime) {
    if (user == null) {
      throw new AppException(ErrorCode.UNAUTHORIZED);
    }
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
    // Đối chiếu tên sau khi AI trích xuất để danh sách chiến dịch nằm trong backend.
    var interpretation = parser.parse(request, referenceTime);
    var matches = campaigns.matchOwnedNames(user, interpretation.campaignNames());
    return new Preview(matches, interpretation.startAt(), interpretation.endAt());
  }

  public record Preview(List<NameMatch> campaigns, Instant startAt, Instant endAt) {
    public Preview {
      campaigns = List.copyOf(campaigns);
    }

    public boolean needsClarification() {
      return campaigns.isEmpty()
          || startAt == null
          || endAt == null
          || campaigns.stream().anyMatch(match -> match.status() != MatchStatus.MATCHED);
    }
  }
}
