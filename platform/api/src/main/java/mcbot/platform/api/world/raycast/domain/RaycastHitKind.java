package mcbot.platform.api.world.raycast.domain;

/** What stopped a {@link RaycastResult} ray. */
public enum RaycastHitKind {
    MISS,
    BLOCK,
    ENTITY,
    FLUID,
    /** A cell in an unloaded chunk stopped observation before the ray reached its endpoint. */
    UNLOADED
}