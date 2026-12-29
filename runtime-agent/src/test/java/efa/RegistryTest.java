package efa;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import static org.junit.jupiter.api.Assertions.*;

class RegistryTest {
    @Test void identitiesSurviveMutation() {
        var registry = new IdentityRegistry();
        var first = new HashMap<String,Integer>();
        var other = new HashMap<String,Integer>();
        long id = registry.id(first,true);
        assertEquals(0,registry.id(other,false));
        assertNotEquals(id,registry.id(other,true));
        first.put("counter",42);
        assertEquals(id,registry.id(first,false));
    }
}
