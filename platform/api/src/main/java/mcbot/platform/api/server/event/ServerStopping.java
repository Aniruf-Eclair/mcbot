package mcbot.platform.api.server.event;

/** Server is shutting down; published before platform facades are cleared. */
public record ServerStopping() implements ServerEvent {}