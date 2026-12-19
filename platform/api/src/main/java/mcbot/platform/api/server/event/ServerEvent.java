package mcbot.platform.api.server.event;

/** Server lifecycle and player signals, delivered on the server thread. */
public sealed interface ServerEvent permits ServerReady, ServerStopping, PlayerJoined, PlayerLeft, PlayerPublicChat {}
