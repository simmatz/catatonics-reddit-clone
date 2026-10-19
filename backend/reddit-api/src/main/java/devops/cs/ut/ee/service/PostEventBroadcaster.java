package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.websocket.PostEvent;
import devops.cs.ut.ee.dto.websocket.PrivatePostEvent;
import lombok.AllArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@AllArgsConstructor
public class PostEventBroadcaster {
    private final SimpMessagingTemplate messagingTemplate;

    private static final String PUBLIC_POSTS_TOPIC = "/topic/posts";
    private static final String USER_POSTS_QUEUE = "/queue/posts";

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPublic(PostEvent event) {
        messagingTemplate.convertAndSend(PUBLIC_POSTS_TOPIC, event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPrivate(PrivatePostEvent event) {
        messagingTemplate.convertAndSendToUser(event.username(), USER_POSTS_QUEUE, event.event());
    }
}
