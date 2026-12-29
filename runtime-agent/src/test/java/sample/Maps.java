package sample;
import org.springframework.statemachine.support.DefaultExtendedState;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public class Maps {
    public static void main(String[] args) {
        CompletableFuture.allOf(CompletableFuture.runAsync(Maps::exercise),
            CompletableFuture.runAsync(Maps::exercise)).join();
    }
    static void exercise() {
        var map = new DefaultExtendedState().getVariables();
        map.put("id",1);
        map.put("id",2);
        map.get("id");
        map.remove("id");
        map.putAll(Map.of("x",3));
        map.clear();
        new HashMap<>().put("unrelated",4);
    }
}
