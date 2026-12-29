package demo;

import java.time.LocalDate;
import java.util.*;
import org.springframework.statemachine.config.StateMachineBuilder;
import org.springframework.stereotype.Service;
import static demo.Status.*;
import static demo.Event.*;

enum Status { NEW, CREATED, VALIDATED, PROCESSING, COMPLETED, REJECTED }
enum Event { CREATE, VALIDATE, PROCESS, COMPLETE, REJECT }

@Service
class Workflow {
    String run(Request request) throws Exception {
        String scenario = request.scenario();
        var builder = StateMachineBuilder.<Status,Event>builder();
        builder.configureStates().withStates().initial(NEW).states(EnumSet.allOf(Status.class));
        builder.configureTransitions()
            .withExternal().source(NEW).target(CREATED).event(CREATE).action(ctx -> {
                var vars = ctx.getExtendedState().getVariables();
                vars.put("clientId",request.clientId());
                vars.put("requestDate",LocalDate.now());
                vars.putAll(Map.of("attempt",1));
            })
            .and().withExternal().source(CREATED).target(VALIDATED).event(VALIDATE)
            .guard(ctx -> ctx.getExtendedState().getVariables().get("clientId") != null && !"deny".equals(scenario))
            .action(ctx -> ctx.getExtendedState().getVariables().put("clientId",request.clientId()+1))
            .and().withExternal().source(VALIDATED).target(REJECTED).event(REJECT)
            .and().withExternal().source(VALIDATED).target(PROCESSING).event(PROCESS).action(ctx -> {
                var vars = ctx.getExtendedState().getVariables();
                vars.get("requestDate");
                if ("missing".equals(scenario)) vars.get("absent");
                if ("error".equals(scenario)) throw new IllegalStateException("Action failed");
            })
            .and().withExternal().source(PROCESSING).target(COMPLETED).event(COMPLETE).action(ctx -> {
                var vars = ctx.getExtendedState().getVariables();
                vars.remove("clientId");
                if ("repeat".equals(scenario)) vars.remove("clientId");
                if ("clear".equals(scenario)) vars.clear();
            });
        var machine = builder.build();
        machine.startReactively().block();
        try {
            machine.sendEvent(CREATE);
            machine.sendEvent(VALIDATE);
            if ("reject".equals(scenario)) machine.sendEvent(REJECT);
            else {
                machine.sendEvent(PROCESS);
                machine.sendEvent(COMPLETE);
            }
            return machine.getState().getId().name();
        } finally { machine.stopReactively().block(); }
    }
}
