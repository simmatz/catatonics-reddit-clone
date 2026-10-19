package devops.cs.ut.ee.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@ExtendWith(MockitoExtension.class)
class WebsocketConfigTest {

    @Mock
    private JwtDecoder jwtDecoder;

    @Mock
    private MessageChannel channel;

    @Mock
    private ChannelRegistration registration;

    private ChannelInterceptor interceptor;

    @BeforeEach
    void setUp() {
        new WebsocketConfig(jwtDecoder).configureClientInboundChannel(registration);

        var captor = ArgumentCaptor.forClass(ChannelInterceptor.class);
        verify(registration).interceptors(captor.capture());
        interceptor = captor.getValue();
    }

    @Test
    void clientSendIsRejected() {
        var message = message(accessor(StompCommand.SEND));

        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(message, channel));
    }

    @Test
    void connectWithValidTokenSetsPrincipalNamedAfterPreferredUsername() {
        var jwt = Jwt.withTokenValue("token")
            .header("alg", "none")
            .claim("preferred_username", "testuser")
            .build();
        when(jwtDecoder.decode("token"))
            .thenReturn(jwt);
        var accessor = accessor(StompCommand.CONNECT);
        accessor.addNativeHeader("Authorization", "Bearer token");

        interceptor.preSend(message(accessor), channel);

        assertEquals("testuser", accessor.getUser().getName());
    }

    @Test
    void connectWithoutTokenStaysAnonymous() {
        var accessor = accessor(StompCommand.CONNECT);

        interceptor.preSend(message(accessor), channel);

        assertNull(accessor.getUser());
        verifyNoInteractions(jwtDecoder);
    }

    private static StompHeaderAccessor accessor(StompCommand command) {
        var accessor = StompHeaderAccessor.create(command);
        accessor.setLeaveMutable(true);
        return accessor;
    }

    private static Message<byte[]> message(StompHeaderAccessor accessor) {
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
