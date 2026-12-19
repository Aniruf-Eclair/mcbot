package mcbot.attention.wake;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import mcbot.attention.exception.AttentionException;
import mcbot.attention.wake.annotation.Wake;
import mcbot.attention.wake.domain.WakeSourceMetadata;
import mcbot.attention.wake.enums.WakePriority;

/**
 * Scans controller classes once for {@code @Wake} methods, caches the metadata, and rejects blank ids,
 * duplicate ids, and negative cooldown/TTL values eagerly.
 */
public final class WakeSourceRegistry {
    private final Map<String, WakeSourceMetadata> metadata;

    public WakeSourceRegistry(Collection<Class<?>> controllerClasses) {
        if (controllerClasses == null) {
            throw new AttentionException("wake.invalid_registry", "Controller class collection is null");
        }
        var scanned = new LinkedHashMap<String, WakeSourceMetadata>();
        for (Class<?> controller : controllerClasses) {
            if (controller == null) {
                throw new AttentionException("wake.invalid_controller", "Controller class is null");
            }
            scan(controller, scanned);
        }
        this.metadata = Collections.unmodifiableMap(scanned);
    }

    public static WakeSourceRegistry scan(Class<?>... controllerClasses) {
        if (controllerClasses == null) {
            throw new AttentionException("wake.invalid_registry", "Controller class array is null");
        }
        return new WakeSourceRegistry(Arrays.asList(controllerClasses));
    }

    private static void scan(Class<?> controller, Map<String, WakeSourceMetadata> out) {
        for (Class<?> type = controller; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.isSynthetic() || method.isBridge()) continue;
                Wake wake = method.getAnnotation(Wake.class);
                if (wake == null) continue;
                String id = wake.id();
                String location = type.getName() + "." + method.getName();
                if (id == null || id.isBlank()) {
                    throw new AttentionException("wake.blank_id", "Wake source id is blank on " + location);
                }
                if (wake.cooldownTicks() < 0) {
                    throw new AttentionException("wake.invalid_cooldown",
                            "Wake source '" + id + "' has negative cooldownTicks on " + location);
                }
                if (wake.ttlTicks() < 0) {
                    throw new AttentionException("wake.invalid_ttl",
                            "Wake source '" + id + "' has negative ttlTicks on " + location);
                }
                WakePriority priority = wake.priority();
                if (priority == null) {
                    throw new AttentionException("wake.invalid_priority",
                            "Wake source '" + id + "' has no priority on " + location);
                }
                var source = new WakeSourceMetadata(id, priority, wake.cooldownTicks(), wake.ttlTicks());
                if (out.putIfAbsent(id, source) != null) {
                    throw new AttentionException("wake.duplicate_id",
                            "Duplicate wake source id '" + id + "' on " + location);
                }
            }
        }
    }

    public Optional<WakeSourceMetadata> metadata(String sourceId) {
        return sourceId == null ? Optional.empty() : Optional.ofNullable(metadata.get(sourceId));
    }

    public Map<String, WakeSourceMetadata> metadata() {
        return metadata;
    }

    public boolean contains(String sourceId) {
        return sourceId != null && metadata.containsKey(sourceId);
    }

    public int size() {
        return metadata.size();
    }
}
