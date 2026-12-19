package mcbot.attention.wake.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.attention.wake.enums.WakePriority;

/** Cached metadata parsed from one {@code @Wake} method declaration. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WakeSourceMetadata {
    private String sourceId;
    private WakePriority priority;
    private int cooldownTicks;
    private int ttlTicks;
}
