package devops.cs.ut.ee.controller;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HealthController {

    private static final int DB_TIMEOUT_SECONDS = 1;

    private final DataSource dataSource;
    private final ApplicationAvailability availability;

    /** Liveness: no external dependencies on purpose. */
    @GetMapping("/healthz")
    public ResponseEntity<String> healthz() {
        return ResponseEntity.ok("ok");
    }

    /** Readiness: the application is ready when the database answers. */
    @GetMapping("/readyz")
    public ResponseEntity<String> readyz() {
        if (availability.getReadinessState() != ReadinessState.ACCEPTING_TRAFFIC) {
            return ResponseEntity.status(503).body("shutting down");
        }
        try (Connection connection = dataSource.getConnection()) {
            if (connection.isValid(DB_TIMEOUT_SECONDS)) {
                return ResponseEntity.ok("ok");
            }
        } catch (SQLException e) {
            // falls through to 503
        }
        return ResponseEntity.status(503).body("database not ready");
    }
}
