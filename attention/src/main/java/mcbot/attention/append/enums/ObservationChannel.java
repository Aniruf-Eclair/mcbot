package mcbot.attention.append.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Origin of historical facts, independent of the method that supplied them. */
@Getter
@RequiredArgsConstructor
public enum ObservationChannel {
    PROXIMITY("proximity"),
    VISION_ENTITY("vision_entity"),
    VISION_BLOCK("vision_block");

    private final String label;
}
