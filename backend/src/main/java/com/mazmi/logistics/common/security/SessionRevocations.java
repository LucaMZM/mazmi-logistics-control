package com.mazmi.logistics.common.security;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;

@Repository
public class SessionRevocations {
  private final JdbcTemplate jdbc;

  public SessionRevocations(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public boolean contains(String fingerprint) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists(select 1 from revoked_access_tokens where fingerprint = ?)",
            Boolean.class,
            fingerprint));
  }

  public void revoke(String fingerprint, Instant expiresAt) {
    jdbc.update(
        "insert into revoked_access_tokens(fingerprint, expires_at) values (?, ?) on conflict do nothing",
        fingerprint,
        Timestamp.from(expiresAt));
  }

  @Scheduled(fixedDelay = 3600000)
  public void removeExpired() {
    jdbc.update("delete from revoked_access_tokens where expires_at <= now()");
  }
}
