package mcbot.platform.api.server.event;

/**
 * Minecraft server is up and mcbot platform wiring is installed ({@code Storage} + live platform context).
 *
 * <p>Not the raw Forge {@code ServerStartedEvent}: timing matches the end of {@code ForgePlatformEvents}
 * {@code onServerStarted} after {@code Storage#install} and {@code ForgePlatformContext#install}, and after
 * {@link mcbot.platform.plugin.PlatformPlugins#fireServerStarted()}. Fired once per server run.
 */
public record ServerReady() implements ServerEvent {}