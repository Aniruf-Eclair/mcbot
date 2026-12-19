package mcbot.platform.api.server;

/**
 * Registers listeners for dedicated/integrated server lifecycle signals published by the platform build.
 */
public interface ServerEvents {

    void add(ServerEventListener listener);

    void remove(ServerEventListener listener);
}