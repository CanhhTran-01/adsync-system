package com.adsync.identity.domain;

import java.util.Optional;
import java.util.UUID;

public interface UserAccounts {
  Optional<UserAccount> findByEmail(String email);

  Optional<UserAccount> findAccountById(UUID id);

  void insertInitialAdmin(UUID id, String email, String passwordHash);

  int insertUser(UUID id, String email, String passwordHash, String displayName);
}
