package flow;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WindowTest {
    @Test void combinesPaths() { assertEquals("/api/{id}", ScannerKt.route("/api/", "/{id}")); }
    @Test void showsProject() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() ->
            assertEquals("Проект · Demo", ((javax.swing.JLabel)new FlowWindow().panel("Demo").getComponent(0)).getText()));
    }
}
