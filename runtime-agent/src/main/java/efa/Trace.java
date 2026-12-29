package efa;

import java.io.*;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

public final class Trace {
    private static PrintWriter output;
    private static boolean values;
    static String prefix;
    private static boolean objects;
    private static final AtomicLong ids = new AtomicLong();
    private static final ThreadLocal<Deque<Frame>> stack = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Pattern sensitive = Pattern.compile("(?i).*(password|passwd|secret|token|authorization|cookie|email|phone|address|card|name|passport|credential|api.?key).*");
    private record Frame(long trace, long id, long parent, String method, long start) {}
    private static volatile int lines;

    static void open(String path, String mode, String packagePrefix) throws IOException {
        output = new PrintWriter(Files.newBufferedWriter(Path.of(path), StandardOpenOption.CREATE_NEW));
        objects = mode.equals("objects");
        values = objects || mode.equals("values");
        prefix = packagePrefix;
    }

    static boolean masked(String key) {
        return !values || sensitive.matcher(key).matches();
    }

    static String preview(String key,Object object) {
        return objects ? new ValuePreview().render(key,object,0) : value(key,object);
    }

    public static String value(String key, Object object) {
        if (!values || sensitive.matcher(key).matches()) return "***";
        if (object == null) return "null";
        if (object instanceof Enum<?> e) return e.name();
        if (object instanceof Boolean || object instanceof Integer || object instanceof Long ||
            object instanceof Double || object instanceof Float || object instanceof Short || object instanceof Byte)
            return object.toString();
        return "<" + object.getClass().getSimpleName() + ">";
    }

    public static void created(Object task) {
        Frame parent = stack.get().peek();
        if (parent != null) Correlation.remember(task,new Correlation.Link(parent.trace,parent.id));
    }

    public static long enter(Object self, Method method, Object[] args) {
        if (lines >= 30000) return 0;
        long id = ids.incrementAndGet();
        Frame parent = stack.get().peek();
        String signature = method.getDeclaringClass().getName() + "." + method.getName() + "(" +
            String.join(",", Arrays.stream(method.getParameterTypes()).map(Class::getTypeName).toList()) + ")";
        var params = method.getParameters();
        var data = new StringJoiner(", ");
        if (parent == null) {
            String correlation = Telemetry.current();
            if (!correlation.isEmpty()) data.add(correlation);
        }
        for (int i = 0; i < Math.min(20,args.length); i++) {
            String key = params[i].getName();
            data.add(key + "=" + preview(key,args[i]));
        }
        long trace = parent == null ? id : parent.trace;
        long caller = parent == null ? 0 : parent.id;
        if (self != null && args.length == 0 && Set.of("call","run","get").contains(method.getName())) {
            var link = Correlation.consume(self);
            if (parent == null && link != null) {
                trace = link.trace();
                caller = link.parent();
                data.add("async");
            }
        }
        stack.get().push(new Frame(trace,id,caller,signature,System.nanoTime()));
        emit("ENTER",data.toString());
        return id;
    }

    public static void exit(long id, Throwable error, Object result) {
        if (id == 0) return;
        var frames = stack.get();
        Frame frame = frames.peek();
        if (frame == null || frame.id != id) return;
        try {
            emit(error == null ? "EXIT" : "ERROR", (error == null ? preview(frame.method,result) : error.getClass().getName())
                + " · " + (System.nanoTime()-frame.start)/1000 + " µs");
        } finally {
            frames.pop();
            if (frames.isEmpty()) stack.remove();
        }
    }

    public static synchronized void emit(String event, String details) {
        if (lines >= 30000) return;
        Frame frame = stack.get().peek();
        String context = frame == null ? "0\t0\t0\t-" : frame.trace+"\t"+frame.id+"\t"+frame.parent+"\t"+frame.method;
        String safe = details.substring(0,Math.min(2048,details.length())).replaceAll("[\\r\\n\\t]"," ");
        output.println(System.currentTimeMillis()+"\t"+Thread.currentThread().getId()+"\t"+context+"\t"+event+"\t"+safe);
        lines++;
        output.flush();
    }
}
