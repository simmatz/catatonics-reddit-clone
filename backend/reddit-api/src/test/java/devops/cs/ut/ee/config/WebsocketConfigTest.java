package devops.cs.ut.ee.config;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;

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

@ExtendWith(MockitoExtension.class)
class WebsocketConfigTest {

    @Mock
    private MessageChannel channel;

    @Mock
    private ChannelRegistration registration;

    private ChannelInterceptor interceptor;

    private static Message<byte[]> message(StompCommand command) {
        var accessor = StompHeaderAccessor.create(command);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @BeforeEach
    void setUp() {
        new WebsocketConfig().configureClientInboundChannel(registration);

        var captor = ArgumentCaptor.forClass(ChannelInterceptor.class);
        verify(registration).interceptors(captor.capture());
        interceptor = captor.getValue();
    }

    @Test
    void clientSendIsRejected() {
        var message = message(StompCommand.SEND);

        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(message, channel));
    }

    @Test
    void connectAndSubscribeAreAllowedWithoutToken() {
        var connect = message(StompCommand.CONNECT);
        var subscribe = message(StompCommand.SUBSCRIBE);

        assertSame(connect, interceptor.preSend(connect, channel));
        assertSame(subscribe, interceptor.preSend(subscribe, channel));
    }
}
