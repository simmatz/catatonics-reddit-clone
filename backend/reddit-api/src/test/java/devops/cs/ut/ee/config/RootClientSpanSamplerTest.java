package devops.cs.ut.ee.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RootClientSpanSamplerTest {

    private InMemorySpanExporter spans;
    private Tracer tracer;

    @BeforeEach
    void setUp() {
        spans = InMemorySpanExporter.create();
        tracer = SdkTracerProvider.builder()
            .setSampler(RootClientSpanSampler.parentBased())
            .addSpanProcessor(SimpleSpanProcessor.create(spans))
            .build()
            .get("test");
    }

    @Test
    void dropsOutgoingCallWithoutRequest() {
        tracer.spanBuilder("SELECT reddit.posts").setSpanKind(SpanKind.CLIENT).startSpan().end();

        assertThat(spans.getFinishedSpanItems()).isEmpty();
    }

    @Test
    void recordsRequestAndCallsInsideIt() {
        var request = tracer.spanBuilder("GET /api/v1/posts").setSpanKind(SpanKind.SERVER).startSpan();
        try (var ignored = request.makeCurrent()) {
            tracer.spanBuilder("SELECT reddit.posts").setSpanKind(SpanKind.CLIENT).startSpan().end();
        }
        request.end();

        assertThat(spans.getFinishedSpanItems()).extracting(SpanData::getName)
            .containsExactlyInAnyOrder("SELECT reddit.posts", "GET /api/v1/posts");
    }
}
