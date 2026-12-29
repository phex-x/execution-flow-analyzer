package demo;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoTest {
    @Autowired TestRestTemplate http;
    String execute(String scenario) {
        return http.postForObject("/orders",new Request(73,scenario),String.class);
    }
    @Test void scenarios() throws Exception {
        assertEquals("ok",http.getForObject("/health",String.class));
        assertEquals("42",http.getForObject("/orders/21",String.class));
        var parallel = CompletableFuture.supplyAsync(() -> execute("clear"));
        assertEquals("REJECTED",execute("reject"));
        assertEquals("COMPLETED",parallel.join());
        assertEquals("CREATED",execute("deny"));
        assertEquals("COMPLETED",execute("missing"));
        assertEquals("COMPLETED",execute("repeat"));
        assertNotEquals("COMPLETED",execute("error"));
        String events = java.nio.file.Files.readString(java.nio.file.Path.of("build/demo.tsv"));
        assertTrue(events.contains("AFTER_GUARD FALSE"));
        assertTrue(events.contains("AFTER_ACTION ERROR"));
        assertTrue(events.contains("ERROR\tjava.lang.IllegalStateException"));
        assertTrue(events.contains("VALIDATED → REJECTED"));
        assertTrue(events.contains("old=73 new=74"));
    }
}
