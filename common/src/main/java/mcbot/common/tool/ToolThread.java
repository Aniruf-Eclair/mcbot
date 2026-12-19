package mcbot.common.tool;

/** Shared thread policy for {@code @McpTool} and {@code @LuaTool}. */
public enum ToolThread {
    INHERIT,
    TICK,
    WORKER
}