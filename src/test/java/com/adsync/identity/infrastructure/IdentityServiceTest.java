package com.adsync.identity.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.AccountUserDetailsService;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.domain.UserAccount;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.identity.domain.UserAccounts;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class IdentityServiceTest {
  private static final String EMAIL = "member@example.test";
  private static final String PASSWORD = "demo-test-password";
  private static final String STORED_PASSWORD_HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);

  private final UserAccounts users = mock(UserAccounts.class);
  private final LoginAuthenticationConfiguration config = new LoginAuthenticationConfiguration();
  private final AuthenticationManager authenticationManager =
      config.authenticationManager(new AccountUserDetailsService(users), config.passwordEncoder());
  private final IdentityService identity = new IdentityService(users, authenticationManager);

  @Test
  void authenticatesEnabledAccountWithNormalizedEmail() {
    UserAccount user = account(true);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));

    assertThat(identity.authenticate("  MEMBER@EXAMPLE.TEST ", PASSWORD))
        .isEqualTo(new CurrentUser(user.id(), EMAIL, "Demo member", Role.USER));
  }

  @Test
  void rejectsIncorrectPassword() {
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(account(true)));

    assertThatThrownBy(() -> identity.authenticate(EMAIL, "wrong-password"))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS))
        .hasCauseInstanceOf(BadCredentialsException.class);
  }

  @Test
  void rejectsUnknownEmailWithTheSameError() {
    assertThatThrownBy(() -> identity.authenticate(EMAIL, PASSWORD))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS))
        .hasCauseInstanceOf(BadCredentialsException.class);
  }

  @Test
  void rejectsDisabledAccountEvenWithTheCorrectPassword() {
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(account(false)));

    assertThatThrownBy(() -> identity.authenticate(EMAIL, PASSWORD))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS))
        .hasCauseInstanceOf(DisabledException.class);
  }

  @Test
  void clearsCredentialsAfterSuccessfulAuthentication() {
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(account(true)));
    var request = UsernamePasswordAuthenticationToken.unauthenticated(EMAIL, PASSWORD);

    var authentication = authenticationManager.authenticate(request);

    assertThat(authentication.getCredentials()).isNull();
    assertThat(((UserDetails) authentication.getPrincipal()).getPassword()).isNull();
  }

  @Test
  void rejectsPasswordsOverBcryptByteLimit() {
    assertThatThrownBy(() -> identity.authenticate(EMAIL, "ệ".repeat(25)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    verifyNoInteractions(users);
  }

  @Test
  void disabledAccountCannotUseItsExistingToken() {
    UserAccount user = account(false);
    when(users.findAccountById(user.id())).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> identity.requireActiveUser(user.id()))
        .isInstanceOf(BadCredentialsException.class);
  }

  @Test
  void findsAnActiveUserForAssignmentByNormalizedEmail() {
    UserAccount user = account(true);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));

    assertThat(identity.findActiveUserIdByEmail("  MEMBER@EXAMPLE.TEST ")).contains(user.id());
  }

  @Test
  void excludesMissingDisabledAndAdminAccountsFromDeviceAssignment() {
    var admin =
        new UserAccount(UUID.randomUUID(), EMAIL, STORED_PASSWORD_HASH, "Admin", Role.ADMIN, true);
    when(users.findByEmail(EMAIL))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(account(false)))
        .thenReturn(Optional.of(admin));

    assertThat(identity.findActiveUserIdByEmail(EMAIL)).isEmpty();
    assertThat(identity.findActiveUserIdByEmail(EMAIL)).isEmpty();
    assertThat(identity.findActiveUserIdByEmail(EMAIL)).isEmpty();
  }

  private UserAccount account(boolean enabled) {
    return new UserAccount(
        UUID.randomUUID(), EMAIL, STORED_PASSWORD_HASH, "Demo member", Role.USER, enabled);
  }
}
