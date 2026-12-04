package et.epl.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.socket.EnableWebSocketSecurity;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;

/**
 * Who may use the live auction WebSocket.
 * <ul>
 *   <li>The user comes from the HTTP session of the handshake (/ws needs DIRECTOR or MANAGER in SecurityConfig).</li>
 *   <li>@EnableWebSocketSecurity requires the CSRF token in the STOMP CONNECT frame (header X-CSRF-TOKEN);
 *       auction.js / market.js send the token of the page.</li>
 *   <li>Only logged-in DIRECTOR / MANAGER users may subscribe to /topic/auction/** and /topic/market.</li>
 *   <li>Clients may not SEND anything: bids are HTTP POSTs. Everything else is denied.</li>
 * </ul>
 */
@Configuration
@EnableWebSocketSecurity
public class WebSocketSecurityConfig {

    @Bean
    public AuthorizationManager<Message<?>> messageAuthorizationManager(
            MessageMatcherDelegatingAuthorizationManager.Builder messages) {
        messages
                // CONNECT, DISCONNECT, heartbeats (no destination)
                .nullDestMatcher().hasAnyRole("DIRECTOR", "MANAGER")
                .simpSubscribeDestMatchers("/topic/auction/*", "/topic/market").hasAnyRole("DIRECTOR", "MANAGER")
                .simpTypeMatchers(SimpMessageType.UNSUBSCRIBE, SimpMessageType.DISCONNECT).authenticated()
                // no SEND from browsers, no other topics
                .anyMessage().denyAll();
        return messages.build();
    }
}
