package com.mazmi.logistics.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;

class WebSocketSessionGuardTest {
  @Test
  void revokedExpiredAndRoleChangedSessionsLoseAccess() {
    JwtService jwt = mock(JwtService.class);
    UserDetailsService users = mock(UserDetailsService.class);
    WebSocketSessionGuard guard = new WebSocketSessionGuard(jwt, users);
    JwtService.SessionIdentity identity =
        new JwtService.SessionIdentity("viewer", "fingerprint", Instant.now().plusSeconds(60));
    var principal =
        new UsernamePasswordAuthenticationToken(
            "viewer", null, List.of(new SimpleGrantedAuthority("ROLE_VIEWER")));
    principal.setDetails(identity);
    when(jwt.isActive(identity)).thenReturn(true);
    when(users.loadUserByUsername("viewer"))
        .thenReturn(User.withUsername("viewer").password("unused").roles("VIEWER").build());
    assertThat(guard.authorized(principal)).isTrue();

    when(jwt.isActive(identity)).thenReturn(false);
    assertThat(guard.authorized(principal)).isFalse();

    when(jwt.isActive(identity)).thenReturn(true);
    when(users.loadUserByUsername("viewer"))
        .thenReturn(User.withUsername("viewer").password("unused").roles("ADMIN").build());
    assertThat(guard.authorized(principal)).isFalse();

    when(users.loadUserByUsername("viewer"))
        .thenReturn(
            User.withUsername("viewer").password("unused").roles("VIEWER").disabled(true).build());
    assertThat(guard.authorized(principal)).isFalse();
  }
}
