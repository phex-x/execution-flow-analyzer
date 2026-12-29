package sample;
import org.springframework.statemachine.config.StateMachineBuilder;
import java.util.EnumSet;

public class Machine {
    enum Status {NEW, CREATED}
    enum Event {CREATE}
    public static void main(String[] args) throws Exception {
        var builder = StateMachineBuilder.<Status,Event>builder();
        builder.configureStates().withStates().initial(Status.NEW).states(EnumSet.allOf(Status.class));
        builder.configureTransitions().withExternal().source(Status.NEW).target(Status.CREATED).event(Event.CREATE)
            .guard(ctx -> Boolean.TRUE.equals(ctx.getExtendedState().getVariables().get("ok")))
            .action(ctx -> ctx.getExtendedState().getVariables().put("created",true));
        var machine = builder.build();
        machine.startReactively().block();
        machine.sendEvent(Event.CREATE);
        if (machine.getState().getId() != Status.NEW) throw new AssertionError();
        machine.getExtendedState().getVariables().put("ok",true);
        machine.sendEvent(Event.CREATE);
        if (machine.getState().getId() != Status.CREATED) throw new AssertionError();
    }
}
