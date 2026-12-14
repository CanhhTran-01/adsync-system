package com.adsync.identity.infrastructure;

import com.adsync.identity.domain.UserAccounts;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;

interface JpaUserAccounts extends Repository<UserEntity, UUID>, UserAccounts {
  // Khóa duy nhất theo email giúp các lần khởi động đồng thời không ghi đè tài khoản.
  @Override
  @Transactional
  @Modifying
  @Query(
      value =
          """
          INSERT INTO users (id, email, password_hash, display_name, role)
          VALUES (:id, :email, :passwordHash, 'Administrator', 'ADMIN')
          ON CONFLICT (email) DO NOTHING
          """,
      nativeQuery = true)
  void insertInitialAdmin(UUID id, String email, String passwordHash);

  @Override
  @Transactional
  @Modifying
  @Query(
      value =
          """
      INSERT INTO users (id, email, password_hash, display_name, role)
      VALUES (:id, :email, :passwordHash, :displayName, 'USER')
      ON CONFLICT (email) DO NOTHING
      """,
      nativeQuery = true)
  int insertUser(UUID id, String email, String passwordHash, String displayName);
}
