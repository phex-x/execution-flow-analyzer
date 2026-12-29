package efa;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** Only an unambiguous handoff is eligible for correlation. */
final class Correlation {
    record Link(long trace,long parent) {}
    private record Pending(WeakReference<Object> task, Link origin) {}
    private static final List<Pending> pending = new ArrayList<>();

    static synchronized void remember(Object task, Link origin) {
        pending.removeIf(entry -> entry.task.get() == null);
        if (pending.size() < 2048) pending.add(new Pending(new WeakReference<>(task),origin));
    }

    static synchronized Link consume(Object task) {
        for (int i=0; i<pending.size(); i++) {
            if (pending.get(i).task.get() == task) return pending.remove(i).origin;
        }
        return null;
    }
}
