package devops.cs.ut.ee.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;

class HealthControllerTest {

    private static ApplicationAvailability availability(ReadinessState state) {
        var availability = mock(ApplicationAvailability.class);
        when(availability.getReadinessState()).thenReturn(state);
        return availability;
    }

    @Test
    void healthzAlwaysReturnsOk() {
        var controller = new HealthController(
            mock(DataSource.class), availability(ReadinessState.ACCEPTING_TRAFFIC));

        assertThat(controller.healthz().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void readyzReturnsOkWhenDatabaseResponds() throws SQLException {
        var dataSource = mock(DataSource.class);
        var connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(1)).thenReturn(true);
        var controller = new HealthController(dataSource, availability(ReadinessState.ACCEPTING_TRAFFIC));

        assertThat(controller.readyz().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void readyzReturns503WhenDatabaseIsDown() throws SQLException {
        var dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("down"));
        var controller = new HealthController(dataSource, availability(ReadinessState.ACCEPTING_TRAFFIC));

        assertThat(controller.readyz().getStatusCode().value()).isEqualTo(503);
    }

    @Test
    void readyzReturns503WhileShuttingDown() {
        var dataSource = mock(DataSource.class);
        var controller = new HealthController(dataSource, availability(ReadinessState.REFUSING_TRAFFIC));

        assertThat(controller.readyz().getStatusCode().value()).isEqualTo(503);
        verifyNoInteractions(dataSource);
    }
}
