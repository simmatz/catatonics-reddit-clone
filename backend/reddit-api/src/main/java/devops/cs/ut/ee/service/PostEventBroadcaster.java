package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.websocket.PostEvent;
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
    private static final String HIDDEN_POSTS_TOPIC = "/queue/posts";

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPublic(PostEvent event) {
        messagingTemplate.convertAndSend(PUBLIC_POSTS_TOPIC, event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onHidden(PostEvent event) {
        messagingTemplate.convertAndSend(HIDDEN_POSTS_TOPIC, event);
    }
}
