package com.mazmi.logistics.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
  public record SessionIdentity(String email, String fingerprint, Instant expiresAt) {}

  private final SecretKey key;
  private final long accessTokenMinutes;
  private final SessionRevocations revocations;

  public JwtService(
      @Value("${app.security.jwt-secret}") String secret,
      @Value("${app.security.access-token-minutes:60}") long accessTokenMinutes,
      SessionRevocations revocations) {
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32)
      throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes");
    if (accessTokenMinutes <= 0)
      throw new IllegalStateException("Access token lifetime must be positive");
    this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    this.accessTokenMinutes = accessTokenMinutes;
    this.revocations = revocations;
  }

  public String issue(String email, String role) {
    Instant now = Instant.now();
    return Jwts.builder()
        .id(UUID.randomUUID().toString())
        .subject(email)
        .claim("role", role)
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plus(accessTokenMinutes, ChronoUnit.MINUTES)))
        .signWith(key)
        .compact();
  }

  public SessionIdentity session(String token) {
    Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    if (claims.getSubject() == null || claims.getExpiration() == null)
      throw new JwtException("Access token is missing required claims");
    return new SessionIdentity(
        claims.getSubject(), fingerprint(token), claims.getExpiration().toInstant());
  }

  public boolean isActive(SessionIdentity session) {
    return session.expiresAt().isAfter(Instant.now())
        && !revocations.contains(session.fingerprint());
  }

  public void revoke(String token) {
    if (token == null || token.isBlank()) return;
    SessionIdentity session;
    try {
      session = session(token);
    } catch (JwtException | IllegalArgumentException ignored) {
      // Invalid or expired cookies are already unusable.
      return;
    }
    revocations.revoke(session.fingerprint(), session.expiresAt());
  }

  public long maxAgeSeconds() {
    return accessTokenMinutes * 60;
  }

  private static String fingerprint(String token) {
    // Hash the signed input, not the signature encoding (which can have aliases).
    String signedInput = token.substring(0, token.lastIndexOf('.'));
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(signedInput.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 unavailable", exception);
    }
  }
}
