package mcbot.platform.api.aniruf.embodiment.client;

/**
 * Loader-neutral asset id parts for embodied aniruf client fallback appearance
 * (vanilla player renderer skin when YSM is absent).
 */
public final class AnirufEmbodimentClientAssets {
    public static final String MOD_NAMESPACE = "mcbot";
    public static final String FALLBACK_ENTITY_TEXTURE_PATH = "textures/entity/aniruf.png";

    /** Mod id for Yes Steve Model; when loaded, platform client render skips fallback skin. */
    public static final String YES_STEVE_MODEL_MOD_ID = "yes_steve_model";

    private AnirufEmbodimentClientAssets() {}
}