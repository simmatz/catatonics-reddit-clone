package devops.cs.ut.ee.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;

class HealthControllerTest {

    private static HealthController controller(ReadinessState state) {
        var availability = mock(ApplicationAvailability.class);
        when(availability.getReadinessState()).thenReturn(state);
        return new HealthController(availability);
    }

    @Test
    void healthzAlwaysReturnsOk() {
        assertThat(controller(ReadinessState.ACCEPTING_TRAFFIC).healthz().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void readyzReturnsOkWhileAcceptingTraffic() {
        assertThat(controller(ReadinessState.ACCEPTING_TRAFFIC).readyz().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void readyzReturns503WhileShuttingDown() {
        assertThat(controller(ReadinessState.REFUSING_TRAFFIC).readyz().getStatusCode().value()).isEqualTo(503);
    }
}
