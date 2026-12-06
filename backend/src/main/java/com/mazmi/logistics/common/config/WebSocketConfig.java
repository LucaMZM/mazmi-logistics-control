package com.mazmi.logistics.common.config;

import com.mazmi.logistics.common.security.WebSocketInboundGuard;
import com.mazmi.logistics.common.security.WebSocketSessionGuard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
  private final String allowedOrigin;
  private final WebSocketInboundGuard inboundGuard;
  private final WebSocketSessionGuard sessionGuard;

  public WebSocketConfig(
      @Value("${app.security.allowed-origin}") String allowedOrigin,
      WebSocketInboundGuard inboundGuard,
      WebSocketSessionGuard sessionGuard) {
    this.allowedOrigin = allowedOrigin;
    this.inboundGuard = inboundGuard;
    this.sessionGuard = sessionGuard;
  }

  @Override
  public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
    registration.addDecoratorFactory(sessionGuard::decorate);
  }

  @Override
  public void configureClientInboundChannel(ChannelRegistration registration) {
    registration.interceptors(inboundGuard);
  }

  @Override
  public void configureMessageBroker(MessageBrokerRegistry registry) {
    registry.enableSimpleBroker("/topic");
    registry.setApplicationDestinationPrefixes("/app");
  }

  @Override
  public void registerStompEndpoints(StompEndpointRegistry registry) {
    registry.addEndpoint("/ws").setAllowedOrigins(allowedOrigin);
  }
}
