package emfeditor.core;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** Stable string keys for the objects shown in the page (tree items, reference choices). */
final class IdMap {
    private final Map<Object, String> keys = new IdentityHashMap<>();
    private final Map<String, Object> objects = new HashMap<>();
    private int next = 1;

    String key(Object object) {
        String key = keys.get(object);
        if (key == null) {
            key = "n" + next++;
            keys.put(object, key);
            objects.put(key, object);
        }
        return key;
    }

    /** The object with the key, or null. */
    Object get(String key) {
        return key == null ? null : objects.get(key);
    }
}
