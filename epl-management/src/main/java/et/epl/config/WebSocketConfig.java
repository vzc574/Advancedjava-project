package et.epl.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Live auction (Stage 10): STOMP over a plain WebSocket at /ws with Spring's simple in-memory broker.
 * <ul>
 *   <li>The server only PUSHES: /topic/auction/{listingId} (a new bid, a new end time, the result) and /topic/market.</li>
 *   <li>Bids are NOT sent over the WebSocket: they are normal HTTP POSTs (validation + CSRF) handled by BidService.</li>
 *   <li>Same origin only (the default). Who may connect and subscribe: WebSocketSecurityConfig.</li>
 * </ul>
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }
}
