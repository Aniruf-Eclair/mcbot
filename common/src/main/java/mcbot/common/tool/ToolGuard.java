package mcbot.common.tool;

/** Shared guard policy for {@code @McpTool} and {@code @LuaTool}. */
public enum ToolGuard {
    INHERIT,
    NONE,
    COMPANION,
    ALIVE,
    UNOBSTRUCTED,
    BODY_CONTROL
}