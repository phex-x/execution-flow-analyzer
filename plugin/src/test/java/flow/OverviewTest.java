package flow;

import com.intellij.openapi.roots.ModuleRootModificationUtil;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.IndexingTestUtil;
import java.nio.file.Path;
import java.util.List;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;

public class OverviewTest extends LightJavaCodeInsightFixtureTestCase {
    @Override protected void setUp() throws Exception {
        super.setUp();
        String spring = "package org.springframework.web.bind.annotation; ";
        myFixture.addClass(spring+"public @interface RestController {}");
        myFixture.addClass(spring+"public @interface GetMapping { String value(); }");
        myFixture.addClass("package org.springframework.stereotype; public @interface Service {}");
    }

    public void testAllRoutesAndServiceBoundary() {
        myFixture.addClass("""
            import org.springframework.web.bind.annotation.*;
            import org.springframework.stereotype.Service;
            @RestController public class Api {
                interface Gateway { void process(); }
                @Service static class Orders implements Gateway {
                    public void process() { helper(); Utility.call(); }
                    void helper() { ThirdService.run(); }
                }
                static class ThirdService {
                    static void run() { FourthService.run(); }
                }
                static class FourthService { static void run() {} }
                static class Utility { static void call() { FourthService.run(); } }
                Gateway gateway;
                @GetMapping("/a") void a() { gateway.process(); }
                @GetMapping("/b") void b() { Utility.call(); }
            }
            """);
        var overview = ServiceOverviewKt.serviceOverview(getProject());
        var routes = overview.loadRoutes(List.of(0,1));
        assertEquals(2,routes.size());
        var first = routes.get(0);
        assertTrue(first.getLabel().contains("GET /a"));
        assertEquals(1,first.getChildren().size());
        var process = first.getChildren().get(0);
        assertTrue(process.getLabel().contains("Orders.process"));
        assertEquals(1,process.getChildren().size());
        var third = process.getChildren().get(0).getChildren().get(0);
        assertTrue(third.getLabel().contains("ThirdService.run"));
        assertTrue(third.getChildren().isEmpty());
        assertTrue(routes.get(1).getChildren().isEmpty());
    }

    public void testLibraryWithAttachedSourcesIsTerminal() throws Exception {
        var base = Path.of(System.getProperty("testLibrary"));
        var classes = VfsUtil.findFile(base.resolve("build/testLibrary/classes"),true);
        var sources = VfsUtil.findFile(base.resolve("src/testLibrary/java"),true);
        ModuleRootModificationUtil.addModuleLibrary(getModule(),"vendor",
            List.of(classes.getUrl()),List.of(sources.getUrl()));
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var external = myFixture.findClass("vendor.BillingService");
        assertTrue(external.getNavigationElement().getContainingFile().getName().endsWith(".java"));
        var sourceMethod = ((com.intellij.psi.PsiClass)external.getNavigationElement()).findMethodsByName("charge",false)[0];
        assertTrue(new Calls().trace(sourceMethod,java.util.Set.of(),"").getChildren().isEmpty());
        myFixture.addClass("""
            import org.springframework.web.bind.annotation.*;
            @RestController public class Payment {
                @GetMapping("/charge") void charge() { vendor.BillingService.charge(); }
            }
            """);
        var calls = ServiceOverviewKt.serviceOverview(getProject()).loadRoutes(List.of(0)).get(0).getChildren();
        assertEquals(1,calls.size());
        assertEquals("Библиотека",calls.get(0).getKind());
        assertEquals("vendor.BillingService.charge()",calls.get(0).getKey());
        assertTrue(calls.get(0).getChildren().isEmpty());
    }
}
