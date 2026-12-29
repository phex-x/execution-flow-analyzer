package efa;

import java.lang.reflect.Method;

/** Read an existing application span without installing a telemetry SDK or changing context. */
final class Telemetry {
    private static final class Access {
        static final Access INSTANCE = resolve();
        final Method current;
        final Method context;
        final Method valid;
        final Method trace;
        final Method span;
        Access(Class<?> api, Class<?> type) throws ReflectiveOperationException {
            current = api.getMethod("current");
            context = api.getMethod("getSpanContext");
            valid = type.getMethod("isValid");
            trace = type.getMethod("getTraceId");
            span = type.getMethod("getSpanId");
        }
        static Access resolve() {
            try {
                var loader = Thread.currentThread().getContextClassLoader();
                return new Access(Class.forName("io.opentelemetry.api.trace.Span",false,loader),
                    Class.forName("io.opentelemetry.api.trace.SpanContext",false,loader));
            } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
        }
    }

    static String current() {
        try {
            var api = Access.INSTANCE;
            if (api == null) return "";
            Object context = api.context.invoke(api.current.invoke(null));
            if (Boolean.TRUE.equals(api.valid.invoke(context)))
                return "otel="+api.trace.invoke(context)+"/"+api.span.invoke(context);
        } catch (Throwable ignored) {
            // Trace collection remains local if a provider is unavailable.
        }
        return "";
    }
}
