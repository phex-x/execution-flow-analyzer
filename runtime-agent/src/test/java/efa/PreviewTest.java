package efa;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PreviewTest {
    static class Payload {
        int count = 7;
        long password = 987654;
        Payload next = this;
        int[] entries = {3,4};
        public String toString() { throw new AssertionError(); }
    }

    @Test void redactsAndStopsCycles() throws Exception {
        var file = java.nio.file.Files.createTempDirectory("preview").resolve("events.tsv");
        Trace.open(file.toString(),"objects","efa.");
        String text = Trace.preview("payload",new Payload());
        assertTrue(text.contains("count=7"));
        assertTrue(text.contains("entries=[3, 4]"));
        assertTrue(text.contains("next=<ref>"));
        assertFalse(text.contains("987654"));
        assertEquals("***",Trace.preview("token",42));
    }
}
