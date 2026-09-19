package devops.cs.ut.ee.cursor;

import devops.cs.ut.ee.exception.InvalidCursorException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.ScrollPosition;

// Opaque cursor for GET /api/v1/posts: base64 of "<createdAt>,<id>", matching the
// (createdAt DESC, id DESC) sort the listing query scrolls through.
public final class PostCursorCodec {

    private static final String CREATED_AT_KEY = "createdAt";
    private static final String ID_KEY = "id";

    private PostCursorCodec() {
    }

    public static String encode(ScrollPosition position) {
        if (!(position instanceof KeysetScrollPosition keysetPosition)) {
            throw new IllegalStateException("Expected a KeysetScrollPosition, got " + position);
        }

        var keys = keysetPosition.getKeys();
        var raw = keys.get(CREATED_AT_KEY) + "," + keys.get(ID_KEY);

        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static ScrollPosition decode(String cursor) {
        try {
            var raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            var parts = raw.split(",", 2);
            var keys = new LinkedHashMap<String, Object>();

            keys.put(CREATED_AT_KEY, LocalDateTime.parse(parts[0]));
            keys.put(ID_KEY, Long.parseLong(parts[1]));

            return ScrollPosition.forward(keys);
        } catch (RuntimeException e) {
            throw new InvalidCursorException("Invalid cursor: " + cursor);
        }
    }
}
