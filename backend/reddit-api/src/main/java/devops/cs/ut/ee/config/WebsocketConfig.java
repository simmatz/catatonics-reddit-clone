package devops.cs.ut.ee.config;

import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration

@EnableWebSocketMessageBroker
public class WebsocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final String USER_DESTINATION_PREFIX = "/user";
    private static final String[] BROKER_TOPICS = {
        "/topic",
        "/queue",
    };

    private static final String[] STOMP_ENDPOINTS = {
        "/api/v1/ws",
    };

    private final JwtDecoder jwtDecoder;

    @Value("${cors.allowed-origins}")
    private String[] allowedOrigins;

    public WebsocketConfig(JwtDecoder jwtDecoder) {
        this.jwtDecoder = jwtDecoder;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint(STOMP_ENDPOINTS).setAllowedOrigins(allowedOrigins);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker(BROKER_TOPICS);
        registry.setUserDestinationPrefix(USER_DESTINATION_PREFIX);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message message, MessageChannel channel) {
                var accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

                if (accessor != null && StompCommand.SEND == accessor.getCommand()) {
                    throw new MessageDeliveryException("Clients are not allowed to send messages");
                }

                if (accessor != null && StompCommand.CONNECT == accessor.getCommand()) {
                    var header = accessor.getFirstNativeHeader("Authorization");
                    if (header != null && header.startsWith("Bearer ")) {
                        var jwt = jwtDecoder.decode(header.substring(7));
                        accessor.setUser(
                            new JwtAuthenticationToken(
                                jwt,
                                List.of(),
                                Objects.requireNonNull(jwt.getClaimAsString("preferred_username"))
                            ));
                    }
                }
                return message;
            }
        });
    }
}
