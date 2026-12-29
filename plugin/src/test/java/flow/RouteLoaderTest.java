package flow;

import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;

public class RouteLoaderTest extends LightJavaCodeInsightFixtureTestCase {
    public void testVisibleRouteOnlyAndCancellation() {
        myFixture.addClass("""
            import org.springframework.web.bind.annotation.*;
            @RestController public class Api {
                @GetMapping("/a") void a() { BookService.read(); }
                @GetMapping("/b") void b() { BookService.write(); }
                static class BookService {
                    static void read() {}
                    static void write() {}
                }
            }
            """);
        var overview = ServiceOverviewKt.serviceOverview(getProject());
        assertEquals(2,overview.getEndpoints().size());
        var tree = new JTree(new DefaultMutableTreeNode("REST"));
        var canvas = new FlowCanvas(tree);
        var loader = new RouteLoader(getProject(),tree,canvas,step -> new DefaultMutableTreeNode(step.getLabel()));
        try {
            loader.show(overview,-1);
            var root = (DefaultMutableTreeNode)tree.getModel().getRoot();
            var first = (RouteNode)root.getChildAt(0);
            assertNull(first.getStep());
            loader.stop();
            loader.show(overview,1);
            var selected = (RouteNode)tree.getModel().getRoot();
            PlatformTestUtil.waitWithEventsDispatching("Selected route",() -> selected.getStep() != null,10);
            assertNull(first.getStep());
            assertEquals("BookService.write",selected.getChildAt(0).toString());
        } finally {
            loader.stop();
        }
    }
}
