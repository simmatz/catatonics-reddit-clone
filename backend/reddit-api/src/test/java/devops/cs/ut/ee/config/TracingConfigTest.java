package devops.cs.ut.ee.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.jdbc.datasource.OpenTelemetryDataSource;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

class TracingConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(TracingConfig.class)
        .withBean(OpenTelemetry.class, OpenTelemetry::noop)
        .withBean(DataSource.class, () -> mock(DataSource.class));

    @Test
    void wrapsTheDataSourceForSqlSpans() {
        runner.run(context -> assertThat(context.getBean(DataSource.class))
            .isInstanceOf(OpenTelemetryDataSource.class));
    }

    @Test
    void tracesOnlyApiRequests() {
        runner.run(context -> {
            var registration = context.getBean("tracingFilter", FilterRegistrationBean.class);
            assertThat(registration.getUrlPatterns()).containsExactly("/api/*");
        });
    }
}
