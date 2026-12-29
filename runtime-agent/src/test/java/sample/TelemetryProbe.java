package sample;

import io.opentelemetry.api.trace.*;

public class TelemetryProbe {
    public static void main(String[] args) throws Exception {
        var context = SpanContext.create("0123456789abcdef0123456789abcdef","0123456789abcdef",
            TraceFlags.getSampled(),TraceState.getDefault());
        try (var scope = Span.wrap(context).makeCurrent()) {
            var worker = new Thread(io.opentelemetry.context.Context.current().wrap(() -> { Probe.twice(1); }));
            worker.start();
            worker.join();
        }
    }
}
