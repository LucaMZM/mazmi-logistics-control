package com.mazmi.logistics.common.security;

import java.io.IOException;
import java.security.Principal;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketSessionDecorator;

@Component
public class WebSocketSessionGuard {
  private final JwtService jwtService;
  private final UserDetailsService users;
  private final Map<String, GuardedSession> sessions = new ConcurrentHashMap<>();

  public WebSocketSessionGuard(JwtService jwtService, UserDetailsService users) {
    this.jwtService = jwtService;
    this.users = users;
  }

  boolean authorized(Principal principal) {
    if (!(principal instanceof Authentication authentication)
        || !authentication.isAuthenticated()
        || !(authentication.getDetails() instanceof JwtService.SessionIdentity identity))
      return false;
    try {
      if (!jwtService.isActive(identity)) return false;
      UserDetails current = users.loadUserByUsername(identity.email());
      return current.isEnabled()
          && Set.copyOf(current.getAuthorities())
              .equals(Set.copyOf(authentication.getAuthorities()));
    } catch (RuntimeException exception) {
      // No operational data may leave the socket if authorization cannot be checked.
      return false;
    }
  }

  public WebSocketHandler decorate(WebSocketHandler handler) {
    return new WebSocketHandlerDecorator(handler) {
      @Override
      public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        GuardedSession guarded = new GuardedSession(session);
        if (!authorized(session.getPrincipal())) {
          guarded.close(CloseStatus.POLICY_VIOLATION);
          return;
        }
        sessions.put(session.getId(), guarded);
        try {
          super.afterConnectionEstablished(guarded);
        } catch (Exception exception) {
          sessions.remove(session.getId(), guarded);
          throw exception;
        }
      }

      @Override
      public void handleMessage(WebSocketSession session, WebSocketMessage<?> message)
          throws Exception {
        GuardedSession guarded = sessions.get(session.getId());
        if (guarded != null && guarded.checkAccess()) super.handleMessage(guarded, message);
      }

      @Override
      public void handleTransportError(WebSocketSession session, Throwable exception)
          throws Exception {
        WebSocketSession guarded = sessions.get(session.getId());
        if (guarded != null) super.handleTransportError(guarded, exception);
      }

      @Override
      public void afterConnectionClosed(WebSocketSession session, CloseStatus status)
          throws Exception {
        GuardedSession guarded = sessions.remove(session.getId());
        if (guarded != null) super.afterConnectionClosed(guarded, status);
      }
    };
  }

  @Scheduled(fixedDelay = 15000)
  public void closeUnauthorizedSessions() {
    for (GuardedSession session : sessions.values()) {
      try {
        session.checkAccess();
      } catch (IOException exception) {
        // Transport closure is best effort; subsequent messages still require authorization.
      }
    }
  }

  private final class GuardedSession extends WebSocketSessionDecorator {
    private GuardedSession(WebSocketSession delegate) {
      super(delegate);
    }

    private boolean checkAccess() throws IOException {
      if (!isOpen()) return false;
      if (authorized(getPrincipal())) return true;
      close(CloseStatus.POLICY_VIOLATION);
      return false;
    }

    @Override
    public void sendMessage(WebSocketMessage<?> message) throws IOException {
      if (checkAccess()) super.sendMessage(message);
    }
  }
}
