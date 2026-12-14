package com.adsync.identity.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.domain.UserAccount;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.identity.domain.UserAccounts;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserProvisioning {
  private final UserAccounts users;
  private final PasswordEncoder passwords;

  public CurrentUser createUser(String email, String password, String displayName) {
    if (password.isBlank() || !UserAccount.fitsBcrypt(password)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    UUID id = UUID.randomUUID();
    String name = displayName.strip();
    String normalizedEmail = UserAccount.normalizeEmail(email);
    if (users.insertUser(id, normalizedEmail, passwords.encode(password), name) == 0) {
      throw new AppException(ErrorCode.USER_EMAIL_EXISTS);
    }
    return new CurrentUser(id, normalizedEmail, name, Role.USER);
  }

  public void requireActiveOperator(UUID id) {
    users
        .findAccountById(id)
        .filter(user -> user.enabled() && user.role() == Role.USER)
        .orElseThrow(() -> new AppException(ErrorCode.INVALID_DEVICE_OPERATOR));
  }
}
