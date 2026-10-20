package devops.cs.ut.ee.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.exporter.prometheus.PrometheusHttpServer;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenTelemetryConfig {

    @Bean(destroyMethod = "close")
    public PrometheusHttpServer prometheusHttpServer() {
        return PrometheusHttpServer.builder()
            .setHost("0.0.0.0")
            .setPort(9464)
            .build();
    }

    @Bean(destroyMethod = "close")
    public SdkMeterProvider sdkMeterProvider(PrometheusHttpServer prometheusHttpServer) {
        return SdkMeterProvider.builder()
            .registerMetricReader(prometheusHttpServer)
            .build();
    }

    @Bean
    public OpenTelemetry openTelemetry(SdkMeterProvider sdkMeterProvider) {
        return OpenTelemetrySdk.builder()
            .setMeterProvider(sdkMeterProvider)
            .build();
    }

    @Bean
    public Meter meter(OpenTelemetry openTelemetry) {
        return openTelemetry.getMeter("reddit-api");
    }
}
