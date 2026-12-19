package mcbot.agent.constant;

public final class QueryLimits {
    public static final int DEFAULT_MAX_TURNS = 48;
    public static final int MAX_PUBLIC_REPLY_CODE_POINTS = 256;
    public static final int MAX_PUBLIC_MESSAGES = 4;
    public static final int MAX_PUBLIC_SCRIPTS = 4;
    public static final int MAX_PUBLIC_SCRIPT_CHARS = 32_768;
    public static final int PUBLIC_SELF_TIMEOUT_SECONDS = 2;
    public static final int PUBLIC_SCRIPT_TIMEOUT_SECONDS = 30;
    public static final int PUBLIC_MESSAGE_METADATA_TOKENS = 64;
    public static final long PUBLIC_LINE_GAP_MILLIS = 1000;
    public static final String TOOL_ROUND_LIMIT_REPLY =
            "无法在有限查询次数内完成信息检索，请缩小问题范围。";

    /** The disk read bound is independent of the model window. */
    public static final int MAX_TRANSCRIPT_READ_BYTES = 1024 * 1024;
    public static final int MAX_TRANSCRIPT_HISTORY_ENTRIES = 120;
    public static final int MAX_TRANSCRIPT_HISTORY_CHARS = 96_000;
    /** Local ceiling when the provider has not advertised a model context limit. */
    public static final int UNKNOWN_MODEL_WINDOW_TOKENS = 128_000;
    public static final int MAX_QUERY_HISTORY_CHARS = 1_500_000;
    public static final int MAX_QUERY_HISTORY_ENTRIES = 8_192;
    public static final int MAX_TOOL_BATCH_ENTRIES = 120;

    public static int historyChars(int modelWindow) {
        long extra = Math.max(0, modelWindow - UNKNOWN_MODEL_WINDOW_TOKENS);
        return (int) Math.min(MAX_QUERY_HISTORY_CHARS, MAX_TRANSCRIPT_HISTORY_CHARS + 2 * extra);
    }

    public static int historyEntries(int modelWindow) {
        int extra = Math.max(0, modelWindow - UNKNOWN_MODEL_WINDOW_TOKENS);
        return Math.min(MAX_QUERY_HISTORY_ENTRIES, MAX_TRANSCRIPT_HISTORY_ENTRIES + extra / 125);
    }

    public static final int RESERVED_OUTPUT_TOKENS = 8_192;
    public static final int MIN_CALIBRATION_TOKENS = 256;
    public static final int MAX_CALIBRATED_MODELS = 16;
    public static final double INITIAL_INPUT_SCALE = 1.25;
    public static final double MAX_INPUT_SCALE = 2.5;
    public static final int MAX_TOOL_RESULT_CHARS = 8_192;
    public static final int MAX_TOOL_DETAIL_CHARS = 128;
    public static final int MAX_TOOL_BATCH_CHARS = 16_384;

    private QueryLimits() {}
}
