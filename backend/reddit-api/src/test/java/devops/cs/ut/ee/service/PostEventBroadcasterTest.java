package devops.cs.ut.ee.service;

import static org.mockito.Mockito.verify;

import devops.cs.ut.ee.dto.websocket.PostEvent;
import devops.cs.ut.ee.dto.websocket.PrivatePostEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
    void onPrivateSendsInnerEventToUserQueue() {
        var inner = PostEvent.voted(1L, 5L);

        broadcaster.onPrivate(new PrivatePostEvent("testuser", inner));

        verify(messagingTemplate).convertAndSendToUser("testuser", "/queue/posts", inner);
    }
}
