package mcbot.attention.algorithm.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Equal scores preserve the producer's order. */
@Getter
@RequiredArgsConstructor
public enum FocusPriority {
    ORIGINAL(0, "unchanged"),
    REPEATED_APPROACH(1, "approach"),
    APPROACH(2, "approach"),
    FIRST_SEEN(3, "first_seen"),
    BLOCK_CHANGE(3, "block_change"),
    INTENT(4, "intent"),
    THREAT(5, "threat");

    private final int score;
    private final String reason;
}
