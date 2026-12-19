package mcbot.aniruf.perception.events;

import mcbot.aniruf.perception.events.enums.SoundKind;
import mcbot.platform.api.server.perception.domain.PerceptionFact;

/** Maps detached sound facts to STEP, LOOP, or TRANSIENT for passive memory and gaze onset. */
public final class SoundClassification {
    private SoundClassification() {}

    public static SoundKind kind(PerceptionFact.Sound fact) {
        if (fact == null || fact.getKey() == null) return SoundKind.TRANSIENT;
        if (step(fact.isStep(), fact.getKey())) return SoundKind.STEP;
        String category = fact.getSourceCategory();
        if (category != null) {
            return switch (category) {
                case "ambient", "music", "record" -> SoundKind.LOOP;
                case "weather" -> fact.getKey().contains("rain") ? SoundKind.LOOP : SoundKind.TRANSIENT;
                default -> SoundKind.TRANSIENT;
            };
        }
        String key = fact.getKey();
        if (key.startsWith("ambient.") || key.startsWith("music.") || key.startsWith("record.")) return SoundKind.LOOP;
        if (key.startsWith("weather.") && key.contains("rain")) return SoundKind.LOOP;
        return SoundKind.TRANSIENT;
    }

    static boolean step(boolean flagged, String key) {
        if (flagged) return true;
        String path = token(key);
        return path != null && (path.equals("step") || path.equals("footstep") || path.endsWith(".step"));
    }

    private static String token(String key) {
        if (key == null || key.isBlank()) return null;
        int colon = key.indexOf(':');
        return colon >= 0 ? key.substring(colon + 1) : key;
    }
}