package devops.cs.ut.ee.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HealthController {

    private final ApplicationAvailability availability;

    /** Liveness: no external dependencies on purpose. */
    @GetMapping("/healthz")
    public ResponseEntity<String> healthz() {
        return ResponseEntity.ok("ok");
    }

    /**
     * Readiness: ready until the shutdown starts. The database is not checked: all replicas share it, so a database
     * outage would take every Pod out of the Service at once and delay the recovery until the next probe.
     */
    @GetMapping("/readyz")
    public ResponseEntity<String> readyz() {
        if (availability.getReadinessState() != ReadinessState.ACCEPTING_TRAFFIC) {
            return ResponseEntity.status(503).body("shutting down");
        }
        return ResponseEntity.ok("ok");
    }
}
