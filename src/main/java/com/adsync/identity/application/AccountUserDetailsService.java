package com.adsync.identity.application;

import com.adsync.identity.domain.UserAccount;
import com.adsync.identity.domain.UserAccounts;
import java.util.List;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccountUserDetailsService implements UserDetailsService {
  private final UserAccounts users;

  @Override
  public UserDetails loadUserByUsername(String email) {
    // Chuẩn hóa email rồi chuyển tài khoản sang kiểu mà Spring Security dùng để xác thực.
    return users
        .findByEmail(UserAccount.normalizeEmail(email))
        .map(AccountPrincipal::new)
        .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
  }

  static final class AccountPrincipal extends User {
    @Getter private final CurrentUser currentUser;

    private AccountPrincipal(UserAccount account) {
      super(
          account.email(),
          account.passwordHash(),
          account.enabled(),
          true,
          true,
          true,
          List.of(new SimpleGrantedAuthority("ROLE_" + account.role().name())));
      this.currentUser = CurrentUser.from(account);
    }
  }
}
