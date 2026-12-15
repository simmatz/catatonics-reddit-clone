package devops.cs.ut.ee.config;

import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.exporter.prometheus.PrometheusHttpServer;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import java.util.Map;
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
    public Meter meter(SdkMeterProvider sdkMeterProvider) {
        return sdkMeterProvider.get("reddit-api");
    }

    @Bean(destroyMethod = "close")
    public OpenTelemetrySdk openTelemetry() {
        return AutoConfiguredOpenTelemetrySdk.builder()
            .addPropertiesSupplier(() -> Map.of(
                "otel.traces.exporter", "none",
                "otel.metrics.exporter", "none",
                "otel.logs.exporter", "none"))
            .addSamplerCustomizer((sampler, configProperties) -> RootClientSpanSampler.parentBased())
            .disableShutdownHook()
            .build()
            .getOpenTelemetrySdk();
    }
}
