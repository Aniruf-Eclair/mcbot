package mcbot.platform.api.aniruf.embodiment.client;

/**
 * Client-side embodied aniruf appearance policy (implemented in loader adapters via render events).
 *
 * <p>When {@link AnirufEmbodimentClientAssets#YES_STEVE_MODEL_MOD_ID} is loaded, YSM owns the skin.
 * Otherwise the loader draws the companion player with {@link AnirufEmbodimentClientAssets} fallback texture
 * for {@link mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity#EMBODIMENT_UUID}.
 */
public interface AnirufEmbodimentClientRender {}