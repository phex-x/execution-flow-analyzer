package efa;

import java.lang.reflect.Array;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.StringJoiner;

/** Reads fields directly. Never invoke application getters, iterators or toString. */
final class ValuePreview {
    private final IdentityHashMap<Object,Boolean> seen = new IdentityHashMap<>();
    private int remaining = 32;

    String render(String key, Object value, int depth) {
        if (Trace.masked(key)) return "***";
        if (value == null) return "null";
        if (value instanceof Number || value instanceof Boolean || value instanceof Enum<?>)
            return Trace.value(key,value);
        Class<?> type = value.getClass();
        String fallback = "<"+type.getSimpleName()+">";
        if (depth >= 3 || remaining <= 0) return fallback;
        if (seen.put(value,true) != null) return "<ref>";
        try {
            if (type.isArray() || type == ArrayList.class) {
                var list = type.isArray() ? null : (ArrayList<?>) value;
                int size = list == null ? Array.getLength(value) : list.size();
                var items = new StringJoiner(", ","[","]");
                for (int i=0; i<size && i<8 && remaining>0; i++) {
                    remaining--;
                    items.add(render(key,list == null ? Array.get(value,i) : list.get(i),depth+1));
                }
                if (size > 8) items.add("…");
                return items.toString();
            }
            if (!type.getName().startsWith(Trace.prefix) || type.getName().contains("$$")) return fallback;
            var fields = new StringJoiner(", ",type.getSimpleName()+"{","}");
            for (var field : type.getDeclaredFields()) {
                int flags = field.getModifiers();
                if (Modifier.isStatic(flags) || Modifier.isTransient(flags) || field.isSynthetic()) continue;
                if (--remaining < 0) { fields.add("…"); break; }
                String name = field.getName();
                if (Trace.masked(name) || !field.trySetAccessible()) fields.add(name+"=***");
                else fields.add(name+"="+render(name,field.get(value),depth+1));
            }
            return fields.toString();
        } catch (Throwable unavailable) {
            return fallback;
        } finally {
            seen.remove(value);
        }
    }
}
