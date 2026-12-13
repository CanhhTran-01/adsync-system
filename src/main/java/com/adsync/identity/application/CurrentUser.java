package com.adsync.identity.application;

import com.adsync.identity.domain.UserAccount;
import com.adsync.identity.domain.UserAccount.Role;
import java.security.Principal;
import java.util.UUID;

public record CurrentUser(UUID id, String email, String displayName, Role role)
    implements Principal {
  static CurrentUser from(UserAccount account) {
    return new CurrentUser(account.id(), account.email(), account.displayName(), account.role());
  }

  @Override
  public String getName() {
    return id.toString();
  }
}
