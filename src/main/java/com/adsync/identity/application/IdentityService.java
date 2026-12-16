package com.adsync.identity.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.AccountUserDetailsService.AccountPrincipal;
import com.adsync.identity.domain.UserAccount;
import com.adsync.identity.domain.UserAccount.DisplayName;
import com.adsync.identity.domain.UserAccounts;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class IdentityService {
  private final UserAccounts users;
  private final AuthenticationManager authenticationManager;

  public CurrentUser authenticate(String email, String password) {
    if (!UserAccount.fitsBcrypt(password)) {
      throw new AppException(ErrorCode.INVALID_CREDENTIALS);
    }

    // Giao việc kiểm tra tài khoản và mật khẩu cho Spring Security trước khi cấp JWT.
    var request = UsernamePasswordAuthenticationToken.unauthenticated(email, password);
    try {
      var authentication = authenticationManager.authenticate(request);
      return ((AccountPrincipal) Objects.requireNonNull(authentication.getPrincipal()))
          .getCurrentUser();
    } catch (BadCredentialsException | AccountStatusException error) {
      throw new AppException(ErrorCode.INVALID_CREDENTIALS, error);
    }
  }

  public CurrentUser requireActiveUser(UUID id) {
    // Đọc lại tài khoản để quyền hiện tại và trạng thái khóa có hiệu lực với JWT đã cấp.
    return users
        .findAccountById(id)
        .filter(UserAccount::enabled)
        .map(CurrentUser::from)
        .orElseThrow(() -> new BadCredentialsException("Account is missing or disabled"));
  }

  public Optional<UUID> findActiveUserIdByEmail(String email) {
    return users
        .findByEmail(UserAccount.normalizeEmail(email))
        .filter(account -> account.enabled() && account.role() == UserAccount.Role.USER)
        .map(UserAccount::id);
  }

  public Map<UUID, String> findDisplayNames(List<UUID> ids) {
    return users.findDisplayNamesByIdIn(ids).stream()
        .filter(account -> account.displayName() != null && !account.displayName().isBlank())
        .collect(Collectors.toMap(DisplayName::id, DisplayName::displayName));
  }
}
