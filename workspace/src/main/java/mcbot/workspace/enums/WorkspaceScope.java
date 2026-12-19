package mcbot.workspace.enums;

public enum WorkspaceScope {
    INSTANCE, WORLD, MEMORY,
    /** Logical mount over WORLD and INSTANCE, never a physical storage root. */
    OVERLAY
}
