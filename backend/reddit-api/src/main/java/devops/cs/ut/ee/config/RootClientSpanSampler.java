package devops.cs.ut.ee.config;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import io.opentelemetry.sdk.trace.samplers.SamplingResult;
import java.util.List;

/**
 * Root sampler: does not record an outgoing call (CLIENT span) that has no request around it, for example the SQL of
 * the scheduled post count, which would otherwise be a one-span trace per Pod every minute. Used as the root of a
 * parent-based sampler, so spans inside a request follow their parent and are all recorded.
 */
public final class RootClientSpanSampler implements Sampler {

    public static Sampler parentBased() {
        return Sampler.parentBased(new RootClientSpanSampler());
    }

    @Override
    public SamplingResult shouldSample(
        Context parentContext,
        String traceId,
        String name,
        SpanKind spanKind,
        Attributes attributes,
        List<LinkData> parentLinks
    ) {
        return spanKind == SpanKind.CLIENT ? SamplingResult.drop() : SamplingResult.recordAndSample();
    }

    @Override
    public String getDescription() {
        return "RootClientSpanSampler";
    }
}
