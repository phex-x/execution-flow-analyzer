package demo;

import jakarta.persistence.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.kafka.core.KafkaTemplate;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@SpringBootApplication
public class Demo {
    public static void main(String[] args) { SpringApplication.run(Demo.class,args); }
}

record Request(long clientId, String scenario) {}
@Entity
class Receipt {
    @Id @GeneratedValue Long id;
    String status;
    protected Receipt() {}
    Receipt(String status) { this.status = status; }
}
interface Receipts extends JpaRepository<Receipt,Long> {}
interface Rule { boolean accepts(long id); }
@Service class Positive implements Rule {
    public boolean accepts(long id) { return id > 0; }
}
@Service class Bounded implements Rule {
    public boolean accepts(long id) { return id < 1000000; }
}
@Service
class Orders {
    private final Receipts repository;
    private final List<Rule> rules;
    private final Workflow workflow;
    Orders(Receipts repository,List<Rule> rules,Workflow workflow) {
        this.repository = repository;
        this.rules = rules;
        this.workflow = workflow;
    }
    String create(Request request) throws Exception {
        for (Rule rule : rules)
            if (!rule.accepts(request.clientId())) throw new IllegalArgumentException("Invalid id");
        var result = workflow.run(request);
        return repository.save(new Receipt(result)).status;
    }
}
@RestController
@RequestMapping("/orders")
class OrderController {
    private final Orders service;
    OrderController(Orders service) { this.service = service; }
    @PostMapping String create(@RequestBody Request request) throws Exception { return service.create(request); }
    @GetMapping("/{id}") CompletableFuture<Long> lookup(@PathVariable long id) {
        return CompletableFuture.supplyAsync(() -> Math.multiplyExact(id,2));
    }
}
@RestController
class StatusController {
    @GetMapping("/health") String health() { return "ok"; }
    @GetMapping("/remote") String remote() {
        return RestClient.create().get().uri("http://localhost:8080/health").retrieve().body(String.class);
    }
}
class KafkaExample {
    void publish(KafkaTemplate<String,String> kafka,String status) { kafka.send("statuses",status); }
}
