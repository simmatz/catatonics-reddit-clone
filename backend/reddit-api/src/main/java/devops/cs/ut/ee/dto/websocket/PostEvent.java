package devops.cs.ut.ee.dto.websocket;

public record PostEvent(EventType eventType, Long postId, Long voteCount) {
    public static PostEvent voted(Long postId, Long voteCount) {
        return new PostEvent(EventType.VOTE, postId, voteCount);
    }

    public static PostEvent created(Long postId) {
        return new PostEvent(EventType.CREATED, postId, null);
    }

    public static PostEvent hidden(Long postId) {
        return new PostEvent(EventType.HIDDEN, postId, null);
    }

    public static PostEvent imageUploaded(Long postId) {
        return new PostEvent(EventType.IMAGE_UPLOADED, postId, null);
    }

    public static PostEvent published(Long postId) {
        return new PostEvent(EventType.IMAGE_UPLOADED, postId, null);
    }
}
