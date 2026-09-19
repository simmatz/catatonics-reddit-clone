package devops.cs.ut.ee.cursor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import devops.cs.ut.ee.exception.InvalidCursorException;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.ScrollPosition;

class PostCursorCodecTest {

    @Test
    void encodeThenDecode_roundTripsToTheSameKeys() {
        var createdAt = LocalDateTime.now();
        var original = ScrollPosition.forward(Map.of("createdAt", createdAt, "id", 42L));

        var cursor = PostCursorCodec.encode(original);
        var decoded = PostCursorCodec.decode(cursor);

        assertThat(decoded).isInstanceOf(KeysetScrollPosition.class);
        var decodedKeys = ((KeysetScrollPosition) decoded).getKeys();
        assertThat(decodedKeys.get("createdAt")).isEqualTo(createdAt);
        assertThat(decodedKeys.get("id")).isEqualTo(42L);
    }

    @Test
    void decode_throwsInvalidCursorException_forGarbageInput() {
        assertThatThrownBy(() -> PostCursorCodec.decode("!!!not-a-valid-cursor!!!"))
            .isInstanceOf(InvalidCursorException.class);
    }
}
