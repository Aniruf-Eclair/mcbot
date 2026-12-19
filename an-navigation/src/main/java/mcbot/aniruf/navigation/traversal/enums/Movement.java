package mcbot.aniruf.navigation.traversal.enums;

public enum Movement {
    WALK, STEP_UP, STEP_DOWN, JUMP, DROP,
    /** Sprint jump over a straight same-height gap. */
    PARKOUR,
    /** Place one support below the destination feet, then advance one horizontal cell. */
    BRIDGE,
    /** Jump and place one support underfoot. The destination feet are one block higher. */
    PILLAR
}
