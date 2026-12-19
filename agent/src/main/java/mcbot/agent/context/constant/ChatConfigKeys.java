package mcbot.agent.context.constant;

/** Stable instance settings shared by disk and the settings editor. */
public final class ChatConfigKeys {
    public static final String TRIGGER_PERCENT = "agent.session.trigger_percent";
    public static final String TARGET_PERCENT = "agent.session.target_percent";
    public static final String PROTECTED_TURNS = "agent.session.protected_turns";
    public static final String MIN_BATCH = "agent.session.min_batch";
    public static final String MAX_SUMMARY_TOKENS = "agent.session.max_summary_tokens";

    private ChatConfigKeys() {}
}
