package mcbot.log.broadcast.constant;

/** Root keys in the world's {@code serverconfig/mcbot-server.toml}. */
public final class PublicLogConfigKeys {
    public static final String PUBLIC_LOG_ENABLED = "publicLogEnabled";
    public static final String PUBLIC_LOG_TOOL_CALLS = "publicLogToolCalls";
    public static final String PUBLIC_LOG_ERRORS_ONLY = "publicLogErrorsOnly";
    public static final String PUBLIC_LOG_AGENT_ERRORS = "publicLogAgentErrors";

    /** Legacy; when MCP keys are absent, {@code true} enables tool-call public log. */
    public static final String BROADCAST_STEPS = "broadcastSteps";

    private PublicLogConfigKeys() {}
}
