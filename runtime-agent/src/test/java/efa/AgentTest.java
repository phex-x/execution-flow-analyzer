package efa;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class AgentTest {
    @Test void capturesNestedCalls(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("events.tsv");
        String classes = Path.of(sample.Probe.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        Process process = new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
            "-javaagent:"+System.getProperty("agent")+"=sample.,"+file+",values",
            "-cp",classes,"sample.Probe").redirectErrorStream(true).redirectOutput(temp.resolve("output").toFile()).start();
        assertEquals(0,process.waitFor(),Files.readString(temp.resolve("output")));
        String events = Files.readString(file);
        assertTrue(events.contains("1\t2\t1\tsample.Probe.twice(int)\tENTER\targ0=21"),events);
        assertTrue(events.contains("1\tsample.Probe$Work.get()\tENTER\tasync"),events);
        assertTrue(events.contains("EXIT\t42"),events);
        assertTrue(events.contains("ERROR\tjava.lang.IllegalStateException"),events);
    }

    @Test void tracksMaps(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("maps.tsv");
        Process process = new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
            "-javaagent:"+System.getProperty("agent")+"=sample.,"+file+",values",
            "-cp",System.getProperty("probeClasspath"),"sample.Maps").redirectErrorStream(true).redirectOutput(temp.resolve("output").toFile()).start();
        assertEquals(0,process.waitFor(),Files.readString(temp.resolve("output")));
        String events = Files.readString(file);
        for (String op : new String[]{"PUT","GET","REMOVE","PUT_ALL","CLEAR"})
            assertTrue(events.contains("\t"+op+"\t"),events);
        assertEquals(2,events.lines().filter(line -> line.contains("old=1 new=2")).count());
        assertFalse(events.contains("unrelated"));
    }

    @Test void tracksTransition(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("state.tsv");
        Process process = new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
            "-javaagent:"+System.getProperty("agent")+"=sample.,"+file+",values",
            "-cp",System.getProperty("probeClasspath"),"sample.Machine").redirectErrorStream(true).redirectOutput(temp.resolve("output").toFile()).start();
        assertEquals(0,process.waitFor(),Files.readString(temp.resolve("output")));
        String events = Files.readString(file);
        assertEquals(1,events.lines().filter(line -> line.split("\t",8)[6].equals("notifyStateChanged") && line.contains("NEW → CREATED")).count(),events);
        assertTrue(events.contains("SNAPSHOT"),events);
    }

    @Test void existingSpan(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("span.tsv");
        Process process = new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
            "-javaagent:"+System.getProperty("agent")+"=sample.,"+file+",masked",
            "-cp",System.getProperty("probeClasspath"),"sample.TelemetryProbe")
            .redirectErrorStream(true).redirectOutput(temp.resolve("output").toFile()).start();
        assertEquals(0,process.waitFor(),Files.readString(temp.resolve("output")));
        String events = Files.readString(file);
        assertTrue(events.contains("otel=0123456789abcdef0123456789abcdef/0123456789abcdef"),events);
        assertTrue(events.contains("arg0=***"));
    }
}
