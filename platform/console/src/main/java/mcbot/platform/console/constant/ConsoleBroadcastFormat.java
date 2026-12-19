package mcbot.platform.console.constant;

/** Plain-text lines for console log / warn / error (in-game broadcast and API result). */
public final class ConsoleBroadcastFormat {

    private ConsoleBroadcastFormat() {}

    /** RGB for log body (white). Forge may use {@code ChatFormatting.WHITE}. */
    public static final int LOG_BODY_RGB = 0xFFFFFF;

    /** RGB for warn label (vanilla yellow, {@code 0xFFFF55}). */
    public static final int WARN_LABEL_RGB = 0xFFFF55;

    /** RGB for warn body (lighter than {@link #WARN_LABEL_RGB}). */
    public static final int WARN_BODY_RGB = 0xFFFFAA;

    /** RGB for error label (vanilla red, {@code 0xFF5555}). */
    public static final int ERROR_LABEL_RGB = 0xFF5555;

    /** RGB for error body (lighter than {@link #ERROR_LABEL_RGB}). */
    public static final int ERROR_BODY_RGB = 0xFFAAAA;

    public static final String WARN_LABEL = "[WARN] ";

    public static final String ERROR_LABEL = "[ERROR] ";

    public static String formattedLog(String body) {
        return body;
    }

    public static String formattedWarn(String body) {
        return WARN_LABEL + body;
    }

    public static String formattedError(String body) {
        return ERROR_LABEL + body;
    }
}