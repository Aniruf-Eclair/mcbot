package mcbot.aniruf.perception.enums;

public enum Visibility {
    VISIBLE,
    /** A visual scan did not yield a hit. This is not a proof of occlusion or absence. */
    NOT_OBSERVED,
    NOT_REQUESTED,
    UNKNOWN_TERRAIN
}
