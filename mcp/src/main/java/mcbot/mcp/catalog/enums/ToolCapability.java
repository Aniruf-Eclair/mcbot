package mcbot.mcp.catalog.enums;

/** Catalog capability tag on {@code @McpTool#agentCapability()}; not a Minecraft / platform port. */
public enum ToolCapability {
    NONE,
    PERCEPTION,
    MOVE_TO,
    WALK,
    COMMAND,
    PUBLIC_CHAT,
    ORDERED_DELIVERY,
    EXPERIENCE_LOOKUP,
    CHAT_ANNOTATION,
    TASK_QUEUE
}