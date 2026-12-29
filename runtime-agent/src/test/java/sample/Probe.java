package sample;
public class Probe {
    static int twice(int n) { return n*2; }
    static class Work implements java.util.function.Supplier<Integer> {
        public Integer get() { return twice(11); }
    }
    static void fail() { throw new IllegalStateException(); }
    public static void main(String[] args) {
        if (twice(21) != 42) throw new AssertionError();
        if (java.util.concurrent.CompletableFuture.supplyAsync(new Work()).join() != 22) throw new AssertionError();
        try { fail(); } catch (IllegalStateException expected) {}
    }
}
