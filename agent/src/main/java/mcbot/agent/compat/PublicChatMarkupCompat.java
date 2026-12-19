package mcbot.agent.compat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tolerant public-chat message tag aliases and metadata stripping (TS minecraft-chat parity). */
public final class PublicChatMarkupCompat {
    private static final String MESSAGE_TAG_NAME = "(?:mes{2,}age|massage|msg)";
    private static final Pattern MESSAGE_METADATA = Pattern.compile(
            "(?:<|&lt;)\\s*(mess(?:a)?ge_id|msg_id|timestamp|segment_id|model_ids|lua_refs)\\s*"
                    + "(?:/\\s*(?:>|&gt;)|(?:>|&gt;)[^<>]*?(?:<|&lt;)\\s*/\\s*\\1\\s*(?:>|&gt;))",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MESSAGE_CLOSE = Pattern.compile(
            "</\\s*(?<name>" + MESSAGE_TAG_NAME + ")\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern MESSAGE_OPEN = Pattern.compile(
            "\\G\\s*<(?<msgtag>" + MESSAGE_TAG_NAME + ")(?:\\s+[^>]*)?>", Pattern.CASE_INSENSITIVE);
    // Preserve the entire tag, even if a condition is malformed or follows ordinary metadata.
    private static final Pattern CONDITION = Pattern.compile("\\b(?:tool|ref|lua|on)(?=[\\s=>])", Pattern.CASE_INSENSITIVE);

    private PublicChatMarkupCompat() {}

    /** Strip model metadata tags before block parsing. */
    public static String stripMessageMetadata(String text) {
        if (text == null || text.isEmpty()) return text == null ? null : text;
        return MESSAGE_METADATA.matcher(text).replaceAll("");
    }

    /**
     * Rewrite plain speech {@code msg}/{@code message} variants to canonical {@code <message>},
     * preserving strict tool/lua/linked forms and close-tag family rules.
     */
    public static String prepareForTaggedParse(String input) {
        if (input == null || input.isEmpty()) return input;
        String stripped = stripMessageMetadata(input);
        StringBuilder out = new StringBuilder();
        int pos = 0;
        Matcher head = MESSAGE_OPEN.matcher(stripped);
        while (pos < stripped.length()) {
            head.region(pos, stripped.length());
            if (!head.lookingAt()) {
                out.append(stripped.charAt(pos++));
                continue;
            }
            String msgTag = head.group("msgtag");
            if (CONDITION.matcher(head.group()).find()) {
                out.append(stripped, head.start(), head.end());
                pos = head.end();
                continue;
            }
            boolean openShort = isShortFamily(msgTag);
            int contentStart = head.end();
            CloseSpan close = findSpeechClose(stripped, contentStart, openShort);
            if (close == null) {
                out.append(stripped, head.start(), contentStart);
                pos = contentStart;
                continue;
            }
            out.append(stripped, head.start(), head.start("msgtag") - 1);
            out.append("<message>");
            out.append(stripped, contentStart, close.contentEnd);
            if (close.closeStart >= 0) {
                out.append("</message>");
                pos = close.closeEnd;
            } else {
                pos = stripped.length();
            }
        }
        return out.toString();
    }

    private static CloseSpan findSpeechClose(String text, int from, boolean openShort) {
        Matcher close = MESSAGE_CLOSE.matcher(text).region(from, text.length());
        if (close.find()) {
            if (!closingMatches(openShort, close.group("name"))) return null;
            return new CloseSpan(close.start(), close.start(), close.end());
        }
        return new CloseSpan(text.length(), -1, text.length());
    }

    static boolean isShortFamily(String openName) {
        return openName != null && openName.equalsIgnoreCase("msg");
    }

    static boolean closingMatches(boolean openShort, String closeName) {
        if (closeName == null) return false;
        if (openShort) return closeName.equalsIgnoreCase("msg");
        if (closeName.equalsIgnoreCase("msg")) return false;
        return closeName.toLowerCase(java.util.Locale.ROOT).matches("mes{2,}age|massage");
    }

    private record CloseSpan(int contentEnd, int closeStart, int closeEnd) {}
}
