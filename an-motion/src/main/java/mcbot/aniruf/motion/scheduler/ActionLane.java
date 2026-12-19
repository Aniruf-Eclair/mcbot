package mcbot.aniruf.motion.scheduler;

/** Exclusive action channels that can contribute independently to the same tick frame. */
public enum ActionLane {
    MOVEMENT,
    LOOK,
    JUMP,
    ATTACK,
    INTERACT
}