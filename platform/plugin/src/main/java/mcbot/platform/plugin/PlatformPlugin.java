package mcbot.platform.plugin;

/**
 * Optional loader-neutral lifecycle hooks invoked by the active platform implementation after
 * server-scoped facades (for example {@link mcbot.platform.storage.Storage}) are installed.
 *
 * <p>Built-in Forge behavior stays on the Forge event bus: {@code @Mod.EventBusSubscriber} classes
 * under {@code mcbot.forge.plugin} forward into {@code mcbot.platform.api} ports. This SPI is for
 * registrable extensions (future task types, wake policy, and similar) that should not hard-code
 * a loader.
 */
public interface PlatformPlugin {

    /** Called after server start wiring (storage roots, platform context, and peers). */
    default void onServerStarted() {}

    /** Called before server stop teardown clears installed facades. */
    default void onServerStopped() {}

    /** Called each server tick at {@code END} phase, after the aniruf session tick. */
    default void onServerTickEnd() {}
}