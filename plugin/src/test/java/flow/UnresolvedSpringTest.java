package flow;

import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import java.util.List;

public class UnresolvedSpringTest extends LightJavaCodeInsightFixtureTestCase {
    public void testMappingsBeforeDependencyResolution() {
        myFixture.addClass("""
            package shop;
            import org.springframework.web.bind.annotation.*;
            @RestController @RequestMapping("/items")
            public class ItemsController {
                private CatalogService catalog;
                @GetMapping("/{id}") void lookup() { catalog.load(); }
                @PostMapping void create() {}
            }
            """);
        myFixture.addClass("package shop; public class CatalogService { public void load() {} }");
        myFixture.addClass("""
            package shop;
            import org.springframework.stereotype.Controller;
            import org.springframework.web.bind.annotation.RequestMapping;
            @Controller public class AccountController {
                @RequestMapping(path="/me",method=RequestMethod.GET) void current() {}
            }
            """);
        myFixture.addClass("""
            package shop;
            @org.springframework.web.bind.annotation.RestController
            public class StatusController {
                @org.springframework.web.bind.annotation.GetMapping("/ready") void ready() {}
            }
            """);
        var result = ServiceOverviewKt.serviceOverview(getProject());
        assertEquals(List.of("AccountController · GET /me","ItemsController · GET /items/{id}",
            "ItemsController · POST /items","StatusController · GET /ready"),
            result.getEndpoints().stream().map(Endpoint::getTitle).toList());
        assertEquals("CatalogService.load",result.loadRoutes(List.of(1)).get(1).getChildren().get(0).getLabel());
    }

    public void testManualRefreshReplacesCachedOverview() {
        var before = ServiceOverviewKt.serviceOverview(getProject());
        assertSame(before,ServiceOverviewKt.serviceOverview(getProject()));
        assertNotSame(before,ServiceOverviewKt.refreshOverview(getProject()));
    }

    public void testOtherFrameworkIsIgnored() {
        myFixture.addClass("""
            import org.springframework.web.bind.annotation.*;
            import unrelated.RestController;
            @RestController public class NotSpring {
                @GetMapping("/skip") void skip() {}
            }
            """);
        myFixture.addClass("""
            import org.springframework.web.bind.annotation.*;
            import unrelated.GetMapping;
            @RestController public class OtherMapping {
                @GetMapping("/skip") void skip() {}
            }
            """);
        assertTrue(new Scanner(getProject()).scan().isEmpty());
    }
}
