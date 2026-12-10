package devops.cs.ut.ee.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import devops.cs.ut.ee.dto.websocket.PostEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessagingTemplate;

@ExtendWith(MockitoExtension.class)
class PostEventBroadcasterTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private PostEventBroadcaster broadcaster;

    @BeforeEach
    void setUp() {
        broadcaster = new PostEventBroadcaster(messagingTemplate);
    }

    @Test
    void onPublicSendsEventToPublicTopic() {
        var event = PostEvent.voted(1L, 5L);

        broadcaster.onPublic(event);

        verify(messagingTemplate).convertAndSend("/topic/posts", event);
    }

    @Test
    void onPublicDoesNotThrowWhenBrokerIsUnavailable() {
        var event = PostEvent.voted(1L, 5L);
        doThrow(new MessageDeliveryException("Message broker not active"))
            .when(messagingTemplate).convertAndSend(anyString(), any(Object.class));

        assertDoesNotThrow(() -> broadcaster.onPublic(event));
    }
}
