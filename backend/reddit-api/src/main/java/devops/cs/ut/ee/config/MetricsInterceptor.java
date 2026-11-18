package devops.cs.ut.ee.config;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.DoubleHistogram;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.LongUpDownCounter;
import io.opentelemetry.api.metrics.Meter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class MetricsInterceptor implements HandlerInterceptor {

    private static final String START_TIME_ATTR = "otelStartTime";

    private final LongCounter requestsTotalCounter;
    private final LongUpDownCounter activeRequestsGauge;
    private final DoubleHistogram requestDurationHistogram;

    public MetricsInterceptor(Meter meter,
                              @Autowired(required = false) BuildProperties buildProperties,
                              @Autowired(required = false) GitProperties gitProperties) {
        String version = (buildProperties != null) ? buildProperties.getVersion() : "dev";

        this.requestsTotalCounter = meter.counterBuilder("http.server.requests.total")
            .setDescription("Total number of HTTP requests")
            .build();

        this.activeRequestsGauge = meter.upDownCounterBuilder("http.server.active_requests")
            .setDescription("Number of currently active HTTP requests")
            .build();

        this.requestDurationHistogram = meter.histogramBuilder("http.server.request.duration")
            .setDescription("HTTP request duration in seconds")
            .setUnit("s")
            .setExplicitBucketBoundariesAdvice(List.of(0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0))
            .build();

        this.activeRequestsGauge.add(0, Attributes.of(AttributeKey.stringKey("method"), "GET"));

        meter.counterBuilder("app.deployments_total")
            .setDescription("Total number of successful deployments")
            .build()
            .add(1, Attributes.of(
                AttributeKey.stringKey("version"), version
            ));

        long commitTimestampEpoch = (gitProperties != null && gitProperties.getCommitTime() != null)
            ? gitProperties.getCommitTime().getEpochSecond()
            : System.currentTimeMillis() / 1000;

        meter.gaugeBuilder("app_commit_timestamp_seconds")
            .setDescription("Timestamp of the last git commit in epoch seconds")
            .buildWithCallback(result -> result.record(
                commitTimestampEpoch,
                Attributes.of(AttributeKey.stringKey("version"), version)
            ));

        meter.upDownCounterBuilder("app.build.info")
            .setDescription("Application build and deployment information")
            .build()
            .add(1, Attributes.of(
                AttributeKey.stringKey("version"), version
            ));
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request,
                             @NonNull HttpServletResponse response,
                             @NonNull Object handler) {
        request.setAttribute(START_TIME_ATTR, System.nanoTime());
        activeRequestsGauge.add(1, Attributes.of(
            AttributeKey.stringKey("method"), request.getMethod()
        ));
        return true;
    }

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request,
                                @NonNull HttpServletResponse response,
                                @NonNull Object handler,
                                Exception ex) {
        activeRequestsGauge.add(-1, Attributes.of(
            AttributeKey.stringKey("method"), request.getMethod()
        ));

        Long startTime = (Long) request.getAttribute(START_TIME_ATTR);
        if (startTime != null) {
            double durationSeconds = (System.nanoTime() - startTime) / 1_000_000_000.0;

            String route = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            if (route == null) {
                route = "unknown";
            }

            Attributes attributes = Attributes.of(
                AttributeKey.stringKey("method"), request.getMethod(),
                AttributeKey.stringKey("route"), route,
                AttributeKey.stringKey("status"), String.valueOf(response.getStatus())
            );

            requestDurationHistogram.record(durationSeconds, attributes);
            requestsTotalCounter.add(1, attributes);
        }
    }
}
