package com.adsync.identity.domain;

import com.adsync.identity.domain.UserAccount.DisplayName;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccounts {
  Optional<UserAccount> findByEmail(String email);

  Optional<UserAccount> findAccountById(UUID id);

  List<DisplayName> findDisplayNamesByIdIn(List<UUID> ids);

  void insertInitialAdmin(UUID id, String email, String passwordHash);

  int insertUser(UUID id, String email, String passwordHash, String displayName);
}
