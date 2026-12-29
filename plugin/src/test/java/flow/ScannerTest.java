package flow;

import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;

public class ScannerTest extends LightJavaCodeInsightFixtureTestCase {
    public void testPatcher() throws Exception {
        var config = com.intellij.execution.application.ApplicationConfigurationType.getInstance()
            .getConfigurationFactories()[0].createTemplateConfiguration(getProject());
        var params = new com.intellij.execution.configurations.JavaParameters();
        var trace = java.nio.file.Files.createTempDirectory("flow-test").resolve("events.tsv");
        getProject().putUserData(TracePatcherKt.getSessionKey(),new Session("demo.,"+trace+",masked,",trace));
        try {
            com.intellij.execution.runners.JavaProgramPatcher.runCustomPatchers(params,
                com.intellij.execution.executors.DefaultRunExecutor.getRunExecutorInstance(),config);
            assertTrue(params.getVMParametersList().getList().stream().anyMatch(a -> a.startsWith("-javaagent:") && a.contains("execution-agent.jar=demo.")));
            assertNotNull(getClass().getResource("/agent/execution-agent.jar"));
        } finally {
            getProject().putUserData(TracePatcherKt.getSessionKey(),null);
            java.nio.file.Files.delete(trace.getParent());
        }
    }

    public void testDemo() throws Exception {
        String pkg = "package org.springframework.web.bind.annotation; ";
        myFixture.addClass(pkg + "public @interface RestController {}");
        for (String name : new String[]{"RequestMapping","GetMapping","PostMapping"})
            myFixture.addClass(pkg + "public @interface "+name+" { String value() default \"\"; }");
        for (String file : new String[]{"Demo.java","Workflow.java"}) {
            var path = java.nio.file.Path.of(System.getProperty("demoSources"),file);
            myFixture.addFileToProject("demo/"+file,java.nio.file.Files.readString(path));
        }
        var endpoints = new Scanner(getProject()).scan();
        assertEquals(4,endpoints.size());
        var root = endpoints.stream().filter(e -> e.getTitle().contains("POST /orders"))
            .findFirst().orElseThrow().getMethod().getElement();
        assertTrue(StateFlowKt.stateFlow(root).getChildren().stream().anyMatch(node -> node.getLabel().contains("VALIDATED → REJECTED")));
        assertTrue(VariablesKt.history(root).getChildren().stream().anyMatch(node -> node.getLabel().equals("clientId")));
        assertTrue(new Calls().trace(root,java.util.Set.of(),"").getChildren().stream().anyMatch(node -> node.getLabel().contains("Orders.create")));
    }

    public void testForwardedVariables() {
        var type = myFixture.addClass("""
            public class Forward {
                interface Variables { void put(String key, int value); }
                interface ExtendedState { Variables getVariables(); }
                void start(ExtendedState extendedState) { record(extendedState.getVariables()); }
                void record(Variables values) { values.put("clientId",5); }
            }
            """);
        var root = type.findMethodsByName("start",false)[0];
        assertEquals("clientId",VariablesKt.history(root).getChildren().get(0).getLabel());
    }

    public void testDataAtCallSite() {
        var type = myFixture.addClass("""
            public class Transfer {
                void create(int input) { int copy = input; use(copy); copy = 12; use(copy); }
                void use(int value) { store(value); }
                void store(int id) {}
            }
            """);
        var graph = new Calls().trace(type.findMethodsByName("create",false)[0],java.util.Set.of(),"");
        var usages = DataFlowKt.dataFlow(graph).getChildren().stream()
            .filter(step -> step.getKey().equals("Transfer.use(int)")).toList();
        assertEquals(2,usages.size());
        assertEquals("input → copy → value",usages.get(0).getChildren().get(0).getLabel());
        assertEquals("12 → copy → value",usages.get(1).getChildren().get(0).getLabel());
    }

    public void testController() {
        String pkg = "package org.springframework.web.bind.annotation; ";
        myFixture.addClass(pkg + "public @interface RestController {}");
        myFixture.addClass(pkg + "public @interface RequestMapping { String value(); }");
        myFixture.addClass(pkg + "public @interface GetMapping { String value(); }");
        myFixture.addClass("""
            import org.springframework.web.bind.annotation.*;
            @RestController @RequestMapping("/api")
            public class Orders {
                @GetMapping("/{id}") public void read(int id) { if (id > 0) work(id); }
                void work(int i) { work(i); }
                void work() {}
                void config() { builder.withExternal().source(NEW).target(CREATED).event(CREATE).guard(check()); }
                void action() { var vars = ctx.getExtendedState().getVariables(); vars.put("id",1); vars.get("id"); other.put("id",2); }
            }
            """);
        var endpoints = new Scanner(getProject()).scan();
        assertEquals(1, endpoints.size());
        assertEquals("Orders · GET /api/{id}", endpoints.get(0).getTitle());
        assertEquals("read", endpoints.get(0).getMethod().getElement().getName());
        var state = StateFlowKt.stateFlow(endpoints.get(0).getMethod().getElement());
        assertEquals("NEW → CREATED · CREATE",state.getChildren().get(0).getLabel());
        assertEquals("guard(check())",state.getChildren().get(0).getChildren().get(0).getLabel());
        var keys = VariablesKt.history(endpoints.get(0).getMethod().getElement()).getChildren();
        assertEquals(1, keys.size());
        assertEquals(2, keys.get(0).getChildren().size());
        var graph = new Calls().trace(endpoints.get(0).getMethod().getElement(), java.util.Set.of(), "");
        assertTrue(DataFlowKt.dataFlow(graph).getChildren().stream().anyMatch(node -> node.getLabel().equals("id → work(i)")));
        var entry = new Event("1","1","1","1","0","Orders.read(int)","ENTER","");
        var nested = new Event("2","1","1","2","1","Orders.work(int)","ENTER","");
        var other = new Event("3","1","1","3","2","Other.unknown()","ENTER","");
        var result = ComparisonKt.comparison(endpoints.get(0).getMethod().getElement(),graph,
            java.util.List.of(entry,nested,other));
        var matched = result.getChildren().get(0).getChildren().get(0);
        assertTrue(matched.getLabel().contains("Вызов обнаружен"));
        assertTrue(matched.getChildren().get(0).getLabel().contains("Не наблюдался"));
        assertEquals("Other.unknown()",result.getChildren().get(1).getChildren().get(0).getLabel());
        var child = graph.getChildren().get(0);
        assertEquals("Orders.work(int)", child.getKey());
        assertTrue(child.getLabel().contains("id > 0"));
        assertTrue(child.getChildren().get(0).getLabel().contains("↻"));
        assertEquals("int id", endpoints.get(0).getInputs().get(0));
    }
}
