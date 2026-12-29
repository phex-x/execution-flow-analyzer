package efa;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import java.lang.instrument.Instrumentation;
import static net.bytebuddy.matcher.ElementMatchers.*;

public class Agent {
    public static void premain(String options, Instrumentation instrumentation) {
        try {
            String[] args = options.split(",",4);
            if (args[0].isBlank() || args.length < 2) return;
            Trace.open(args[1], args.length > 2 ? args[2] : "masked",args[0]);
            var app = nameStartsWith(args[0]).and(not(nameContains("$$"))).and(not(nameStartsWith("efa.")));
            if (args.length > 3 && !args[3].isBlank()) app = app.and(not(nameStartsWith(args[3])));
            new AgentBuilder.Default(new net.bytebuddy.ByteBuddy().ignore(none())).disableClassFormatChanges()
                .type(app)
                .transform((builder, type, loader, module, domain) -> builder.visit(Advice.to(Methods.class)
                    .on(isMethod().and(not(isAbstract())).and(not(isNative())).and(not(isBridge()))))
                .visit(Advice.to(Task.class).on(isConstructor().and(isDeclaredBy(
                    hasSuperType(namedOneOf("java.lang.Runnable","java.util.concurrent.Callable","java.util.function.Supplier")))))))
                .installOn(instrumentation);
            SpringHooks.install(instrumentation);
        } catch (Throwable failure) {
            System.err.println("Execution Flow: " + failure.getClass().getName());
        }
    }

    public static class Task {
        @Advice.OnMethodExit(suppress=Throwable.class)
        public static void constructed(@Advice.This Object task) { Trace.created(task); }
    }

    public static class Methods {
        @Advice.OnMethodEnter(suppress = Throwable.class)
        public static long enter(@Advice.This(optional=true) Object self, @Advice.Origin java.lang.reflect.Method method, @Advice.AllArguments Object[] args) {
            long id = Trace.enter(self,method,args);
            SpringHooks.callback(method,args,"BEFORE",null,null);
            return id;
        }
        @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
        public static void exit(@Advice.Origin java.lang.reflect.Method method, @Advice.AllArguments Object[] args, @Advice.Enter long span, @Advice.Thrown Throwable error,
            @Advice.Return(typing = net.bytebuddy.implementation.bytecode.assign.Assigner.Typing.DYNAMIC) Object result) {
            SpringHooks.callback(method,args,"AFTER",result,error);
            Trace.exit(span,error,result);
        }
    }
}
