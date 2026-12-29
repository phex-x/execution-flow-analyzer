package efa;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import java.lang.instrument.Instrumentation;
import java.util.*;
import java.lang.ref.WeakReference;
import static net.bytebuddy.matcher.ElementMatchers.*;

public final class SpringHooks {
    private static final String SUPPORT = "org.springframework.statemachine.support.";
    private static final List<WeakReference<Object>> maps = new ArrayList<>();
    private static final ThreadLocal<Boolean> recording = ThreadLocal.withInitial(() -> false);

    static void install(Instrumentation agent) {
        new AgentBuilder.Default().disableClassFormatChanges()
            .type(named(SUPPORT+"DefaultExtendedState"))
            .transform((b,t,l,m,d) -> b.visit(Advice.to(Register.class).on(named("getVariables"))))
            .type(named(SUPPORT+"ObservableMap"))
            .transform((b,t,l,m,d) -> b.visit(Advice.to(Operation.class)
                .on(namedOneOf("put","get","remove","putAll","clear","containsKey"))))
            .type(nameStartsWith(SUPPORT).and(not(namedOneOf(SUPPORT+"ObservableMap",SUPPORT+"DefaultExtendedState"))))
            .transform((b,t,l,m,d) -> b.visit(Advice.to(State.class)
                .on(namedOneOf("notifyTransitionStart","notifyTransitionEnd","notifyStateChanged").and(takesArguments(1)))))
            .installOn(agent);
    }

    public static synchronized boolean known(Object map, boolean add) {
        maps.removeIf(ref -> ref.get() == null);
        for (var ref : maps) if (ref.get() == map) return true;
        if (add && maps.size() < 4096) maps.add(new WeakReference<>(map));
        return false;
    }

    public static class Register {
        @Advice.OnMethodExit(suppress=Throwable.class)
        public static void register(@Advice.Return Object map) { SpringHooks.known(map,true); }
    }

    public static class Operation {
        @Advice.OnMethodExit(suppress=Throwable.class)
        public static void record(@Advice.This Object map, @Advice.Origin("#m") String op,
            @Advice.AllArguments Object[] args,
            @Advice.Return(typing=net.bytebuddy.implementation.bytecode.assign.Assigner.Typing.DYNAMIC) Object result) {
            SpringHooks.operation(map,op,args,result);
        }
    }

    public static void operation(Object map,String op,Object[] args,Object result) {
        if (recording.get() || !known(map,false)) return;
        recording.set(true);
        try {
            String key = args.length == 0 || op.equals("putAll") ? "*" : key(args[0]);
            String data = switch (op) {
                case "put" -> "old="+Trace.value(key,result)+" new="+Trace.value(key,args[1]);
                case "get","containsKey" -> "read="+Trace.value(key,result);
                case "remove" -> "old="+Trace.value(key,result);
                default -> "";
            };
            var source = StackWalker.getInstance().walk(frames -> frames.filter(f ->
                !f.getClassName().startsWith("efa.") && !f.getClassName().startsWith(SUPPORT))
                .findFirst().map(Object::toString).orElse("?"));
            Trace.emit(op.equals("putAll") ? "PUT_ALL" : op.toUpperCase(Locale.ROOT),
                "map="+System.identityHashCode(map)+" key="+key+" "+data+" "+source);
        } finally { recording.remove(); }
    }

    private static String key(Object object) {
        return object instanceof String text && text.matches("[A-Za-z_][A-Za-z_0-9]{0,48}") ? text : "?";
    }

    public static void callback(java.lang.reflect.Method method,Object[] args,String stage,Object result,Throwable error) {
        if (args.length == 0 || !method.getParameterTypes()[args.length-1].getName()
            .equals("org.springframework.statemachine.StateContext")) return;
        try {
            String role = method.getReturnType() == boolean.class ? "GUARD" : "ACTION";
            String outcome = error != null ? " ERROR" : Boolean.FALSE.equals(result) ? " FALSE" :
                Boolean.TRUE.equals(result) ? " TRUE" : "";
            snapshot(stage+"_"+role+outcome,args[args.length-1]);
        } catch (Throwable ignored) {
            // Context may be provided by a custom library implementation.
        }
    }

    public static class State {
        @Advice.OnMethodEnter(suppress=Throwable.class)
        public static void state(@Advice.Origin("#m") String name,@Advice.Argument(0) Object context) throws Exception {
            SpringHooks.snapshot(name,context);
        }
    }

    private static Object read(Object object,String method) throws Exception {
        return object == null ? null : object.getClass().getMethod(method).invoke(object);
    }

    public static void snapshot(String event,Object context) throws Exception {
        Object machine = read(context,"getStateMachine");
        Map<?,?> map = (Map<?,?>)read(read(context,"getExtendedState"),"getVariables");
        String info = "machine="+System.identityHashCode(machine)+" map="+System.identityHashCode(map)
            +" "+Trace.value("source",read(read(context,"getSource"),"getId"))+" → "
            +Trace.value("target",read(read(context,"getTarget"),"getId"))+" event="+Trace.value("event",read(context,"getEvent"));
        Trace.emit(event,info);
        if (map == null) return;
        StringJoiner variables = new StringJoiner(", ");
        int count = 0;
        for (var entry : map.entrySet()) {
            if (++count > 40) break;
            String name = key(entry.getKey());
            variables.add(name+"="+Trace.value(name,entry.getValue()));
        }
        Trace.emit("SNAPSHOT",info+" phase="+event+" vars="+variables+(count > 40 ? " [partial]" : " [end]"));
    }
}
