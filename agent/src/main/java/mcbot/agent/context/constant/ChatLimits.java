package mcbot.agent.context.constant;

import mcbot.agent.constant.QueryLimits;

public final class ChatLimits {
    public static final int MAX_TURNS = QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES / 2;
    // A batch must fit with its initiating messages. Lua can run after the final batch.
    public static final int MAX_ACTIONS = QueryLimits.DEFAULT_MAX_TURNS
            * (QueryLimits.MAX_TOOL_BATCH_ENTRIES - 2) + QueryLimits.MAX_PUBLIC_SCRIPTS;

    // Defaults for the five instance settings. Active queries use their own snapshot.
    public static final int MAX_STORED_TURNS = QueryLimits.MAX_QUERY_HISTORY_ENTRIES;
    public static final int MAX_ACTIVE_CHECKPOINT_BYTES = 2 * 1024 * 1024;
    public static final int LOCAL_TRIGGER_PERCENT = 20;
    public static final int LOCAL_SAVINGS_PERCENT = 4;
    public static final long LOCAL_COOLDOWN_MILLIS = 20 * 60_000L;
    public static final int PROTECTED_TURNS = 6;
    public static final int MIN_BATCH = 4;
    public static final int MAX_SUMMARY_TOKENS = 1024;
    public static final int IDLE_PERCENT = 40;
    public static final int TARGET_PERCENT = 10;

    public static final int MIN_SUMMARY_TOKENS = 256;
    public static final int SUMMARY_BUDGET_DIVISOR = 10;
    public static final int SUMMARY_TOKEN_CEILING = 3_200;
    // Keep model-independent recovery archives small enough to summarize in later queries.
    public static final int RECOVERY_INPUT_TOKENS = 9_830;
    public static final int SUMMARY_CHARS = 512;
    public static final int QUOTE_CHARS = 180;
    public static final int SUBJECT_CHARS = 48;
    public static final int ITEMS_PER_SEGMENT = 12;
    public static final int RECALL_ITEMS = 4;
    public static final int MAX_RECALL_TOKENS = 1024;
    public static final int MAX_SUMMARY_INPUT_TOKENS = 16_384;
    public static final int MAX_SUMMARY_CHARS = 4096;
    public static final int MAX_ACTIVE_CHARS = QueryLimits.MAX_TRANSCRIPT_HISTORY_CHARS;
    public static final int PRIORITY_PERCENT = 65;
    public static final int PROJECTION_PERCENT = 85;
    public static final int SUMMARY_RETRY_SECONDS = 15;
    public static final int MAX_BACKOFF_STEPS = 4;
    public static final int MAX_INDEX_PAGE = 100;

    private ChatLimits() {}
}
