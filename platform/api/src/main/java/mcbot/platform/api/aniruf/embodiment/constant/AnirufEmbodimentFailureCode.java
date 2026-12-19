package mcbot.platform.api.aniruf.embodiment.constant;

/** Loader-neutral failure codes for {@link mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult}. */
public final class AnirufEmbodimentFailureCode {
    public static final String NOT_SERVER_THREAD = "not_server_thread";
    public static final String UNKNOWN_DIMENSION = "unknown_dimension";
    public static final String SPAWN_FAILED = "spawn_failed";
    public static final String NOT_DEAD = "not_dead";
    public static final String RESPAWN_FAILED = "respawn_failed";

    private AnirufEmbodimentFailureCode() {}
}