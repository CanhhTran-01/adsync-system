package com.adsync.identity.application;

import com.adsync.identity.domain.UserAccount;
import com.adsync.identity.domain.UserAccounts;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class InitialAdmin implements ApplicationRunner {
  private final UserAccounts users;
  private final PasswordEncoder passwords;
  private final Validator validator;
  private final String email;
  private final String password;

  InitialAdmin(
      UserAccounts users,
      PasswordEncoder passwords,
      Validator validator,
      @Value("${adsync.identity.admin-email}") String email,
      @Value("${adsync.identity.admin-password}") String password) {
    this.users = users;
    this.passwords = passwords;
    this.validator = validator;
    this.email = UserAccount.normalizeEmail(email);
    this.password = password;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (email.isEmpty() && password.isEmpty()) {
      return;
    }
    if (!validator.validate(new AdminEmail(email)).isEmpty()
        || password.isBlank()
        || !UserAccount.fitsBcrypt(password)) {
      throw new IllegalStateException(
          "Set ADSYNC_ADMIN_EMAIL to a valid email and ADSYNC_ADMIN_PASSWORD to 1–72 UTF-8 bytes");
    }

    // Tạo tài khoản theo email cấu hình. Kho dữ liệu giữ nguyên tài khoản đã tồn tại.
    users.insertInitialAdmin(UUID.randomUUID(), email, passwords.encode(password));
  }

  private record AdminEmail(@NotBlank @Email @Size(max = 254) String value) {}
}
