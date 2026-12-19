package mcbot.aniruf.perception.scene.enums;

/** Binding, freshness and live scene checks for a resolved observation reference. */
public enum SceneReferenceLiveStatus {
    VALID,
    UNKNOWN_REFERENCE,
    STALE_BINDING,
    WRONG_DIMENSION,
    UNKNOWN_DIMENSION,
    EXPIRED,
    REFERENCE_CHANGED,
    UNKNOWN_TERRAIN
}