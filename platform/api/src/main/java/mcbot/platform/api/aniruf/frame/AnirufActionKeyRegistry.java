package mcbot.platform.api.aniruf.frame;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional catalog of {@link AnirufActionKey} instances for validation and documentation.
 *
 * <p>Each key {@link AnirufActionKey#id()} must be unique. Duplicate {@link AnirufActionKey#phase()}
 * values are allowed (ties sort by key reference order in the frame map, then stable registry order).
 *
 * <p>Built-in keys are registered at class init via {@link AnirufActionKeys}.
 */
public final class AnirufActionKeyRegistry {

    private static final Map<String, AnirufActionKey<?>> BY_ID = new LinkedHashMap<>();

    private AnirufActionKeyRegistry() {}

    static void registerBuiltin(AnirufActionKey<?> key) {
        register(key);
    }

    /**
     * Registers a key once (typically in a static initializer). Throws if {@link AnirufActionKey#id()}
     * is already registered.
     */
    public static void register(AnirufActionKey<?> key) {
        AnirufActionKey<?> previous = BY_ID.putIfAbsent(key.id(), key);
        if (previous != null) {
            throw new IllegalStateException(
                    "duplicate AnirufActionKey id: " + key.id() + " (existing=" + previous + ")");
        }
    }

    public static AnirufActionKey<?> byId(String id) {
        return BY_ID.get(id);
    }

    public static Collection<AnirufActionKey<?>> all() {
        return Collections.unmodifiableCollection(BY_ID.values());
    }
}