package mcbot.platform.api.aniruf;

/**
 * Registers {@link AnirufTickListener}s for the world session. Implemented by the platform build.
 *
 * @deprecated Prefer {@link mcbot.platform.api.aniruf.driver.AnirufTickDriver} on {@link AnirufSession};
 *     tick bus is no longer invoked from the main aniruf tick path.
 */
@Deprecated
public interface AnirufTickBus {
    void add(AnirufTickListener listener);

    void remove(AnirufTickListener listener);
}