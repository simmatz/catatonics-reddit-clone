package devops.cs.ut.ee.util;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Map;

public record Cursor(OffsetDateTime createdAt, Long id) {
    public String encode() {
        String value = createdAt + "|" + id;
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    public Map<String, Object> getKeys() {
        return Map.of("createdAt", createdAt,
            "id", id);
    }

    public static Cursor decode(String cursor) {
        String value = new String(Base64.getDecoder().decode(cursor), StandardCharsets.UTF_8);
        String[] parts = value.split("\\|");
        return new Cursor(OffsetDateTime.parse(parts[0]), Long.parseLong(parts[1]));
    }
}
