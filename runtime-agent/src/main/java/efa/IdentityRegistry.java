package efa;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/** Resolve identities without calling equals/hashCode on an application's collections. */
final class IdentityRegistry {
    private static final class Key extends WeakReference<Object> {
        final int hash;
        Key(Object object, ReferenceQueue<Object> queue) {
            super(object,queue);
            hash = System.identityHashCode(object);
        }
        public int hashCode() { return hash; }
        public boolean equals(Object other) {
            if (other == this) return true;
            Object target = get();
            return target != null && other instanceof Key key && target == key.get();
        }
    }

    private final Map<Key,Long> ids = new HashMap<>();
    private final ReferenceQueue<Object> expired = new ReferenceQueue<>();
    private long sequence;

    synchronized long id(Object object,boolean register) {
        if (object == null) return 0;
        for (var ref = expired.poll(); ref != null; ref = expired.poll()) ids.remove(ref);
        var key = new Key(object,register ? expired : null);
        Long previous = ids.get(key);
        if (previous != null) return previous;
        if (!register || ids.size() >= 8192) return 0;
        ids.put(key,++sequence);
        return sequence;
    }
}
