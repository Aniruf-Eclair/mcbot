package mcbot.agent.memory.domain;

import java.nio.charset.StandardCharsets;
import mcbot.agent.memory.ChatJournal;

/**
 * Canonical observation source identity for impression index dedupe. When {@code source_ref} is present it
 * is authoritative; the historic five-part scope formula applies only when decoding legacy archives that
 * stored {@link ObservationInformationKey} without an opaque ref.
 */
public final class ObservationSourceKeys {
    public static final String CLOCK_SERVER_TICK = "server_tick";

    private ObservationSourceKeys() {}

    public static String canonicalScope(ObservationSource source) {
        if (source == null) {
            return null;
        }
        String ref = source.getSourceRef();
        if (ref != null && !ref.isBlank()) {
            return ref;
        }
        return legacyScope(source);
    }

    public static String impressionId(ObservationSource source) {
        String scope = canonicalScope(source);
        if (scope == null) {
            return null;
        }
        return "observation:" + ChatJournal.digest(scope.getBytes(StandardCharsets.UTF_8));
    }

    public static String legacyScope(ObservationSource source) {
        if (source == null || source.getBindingGeneration() == null) {
            return null;
        }
        ObservationInformationKey key = source.getInformationKey();
        if (key == null || key.getIdentity() == null || key.getDimension() == null || key.getDimension().isBlank()) {
            return null;
        }
        return source.getBindingGeneration()
                + ":" + key.getDimension()
                + ":" + key.getIdentity()
                + ":" + key.getAttribute()
                + ":" + key.getRole();
    }
}