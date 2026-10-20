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
    private static final String PUBLIC_POSTS_TOPIC = "/topic/posts";

    private final SimpMessagingTemplate messagingTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPublic(PostEvent event) {
        messagingTemplate.convertAndSend(PUBLIC_POSTS_TOPIC, event);
    }
}
