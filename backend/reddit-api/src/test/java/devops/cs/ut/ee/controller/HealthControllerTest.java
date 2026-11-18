package devops.cs.ut.ee.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class HealthControllerTest {

    @Test
    void healthzAlwaysReturnsOk() {
        var controller = new HealthController(mock(DataSource.class));

        assertThat(controller.healthz().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void readyzReturnsOkWhenDatabaseResponds() throws SQLException {
        var dataSource = mock(DataSource.class);
        var connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(1)).thenReturn(true);

        assertThat(new HealthController(dataSource).readyz().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void readyzReturns503WhenDatabaseIsDown() throws SQLException {
        var dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("down"));

        assertThat(new HealthController(dataSource).readyz().getStatusCode().value()).isEqualTo(503);
    }
}
