package mcbot.attention.wake.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.attention.wake.enums.WakePriority;
import mcbot.common.basic.BasicParam;

/**
 * Detached minimal fact emitted by a wake source. Carries no world handles and no model prompt text.
 * A zero/blank scope field means "inherit the runtime's current scope".
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WakeSignal implements BasicParam {
    private String sourceId;
    /** Server tick of the fact; must not be in the future relative to the intake clock. */
    private long serverTick;
    /** Binding generation or 0 when not specified. */
    private long bindingGeneration;
    /** Dimension key or null/blank when not specified. */
    private String dimensionKey;
    private String subject;
    private String taskId;
    /** Stable event identifier; blank falls back to a derived source+subject+taskId key. */
    private String eventId;
    /** Minimal reason code, never prompt text. */
    private String reason;
    /** Explicit expiry tick or 0 to derive from the source TTL / runtime default. */
    private long expiresTick;
    /** Priority hint; null falls back to the source annotation priority. */
    private WakePriority priority;
    /** Evidence reference; bounded when copied into a proposal. */
    private String evidence;
}
