package devops.cs.ut.ee.dto.websocket;

public record PostEvent(EventType eventType, Long postId, Long score) {
    public static PostEvent voted(Long postId, Long score) {
        return new PostEvent(EventType.VOTE, postId, score);
    }

    public static PostEvent created(Long postId) {
        return new PostEvent(EventType.CREATED, postId, null);
    }

    public static PostEvent hidden(Long postId) {
        return new PostEvent(EventType.HIDDEN, postId, null);
    }
}
