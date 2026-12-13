package com.adsync.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.adsync.identity.domain.UserAccounts;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class InitialAdminTest {
  private final UserAccounts users = mock(UserAccounts.class);
  private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
  private final DefaultApplicationArguments args = new DefaultApplicationArguments();

  @Test
  void createsAdminWithNormalizedEmailAndHashedPassword() {
    String password = "demo-test-password";
    run(" ADMIN@EXAMPLE.TEST ", password);

    var storedHash = ArgumentCaptor.forClass(String.class);
    verify(users)
        .insertInitialAdmin(any(UUID.class), eq("admin@example.test"), storedHash.capture());
    assertThat(storedHash.getValue()).isNotEqualTo(password);
    assertThat(passwords.matches(password, storedHash.getValue())).isTrue();
  }

  @Test
  void skipsBootstrapWhenBothValuesAreEmpty() {
    run("", "");

    verifyNoInteractions(users);
  }

  @Test
  void rejectsPartialBootstrapConfiguration() {
    assertThatThrownBy(() -> run("admin@example.test", ""))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADSYNC_ADMIN_PASSWORD");
    verifyNoInteractions(users);
  }

  private void run(String email, String password) {
    try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
      new InitialAdmin(users, passwords, factory.getValidator(), email, password).run(args);
    }
  }
}
