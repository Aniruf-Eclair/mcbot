package mcbot.agent.context;

import static mcbot.agent.context.constant.ChatLimits.*;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.SegmentSummary;

/** Decode a single isolated archive page. Player identity and timestamps always come from the archive. */
public final class SegmentSummaries {
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create();
    private static final Set<String> FIELDS = Set.of("message_id", "source", "kind", "subject", "quote");
    private static final Set<String> KINDS = Set.of("fact", "location", "commitment", "open", "correction", "retraction");
    private static final Pattern UNSAFE = Pattern.compile(
            "(?i)[\\p{Cc}\\p{Cf}]|</?\\s*(?:think(?:ing)?|analysis|tool\\w*|message|silence|system)\\b|"
                    + "tool_call|reasoning_content|run_command|move_to|walk_to|walk_relative|(?<![a-z0-9_])walk(?![a-z0-9_])|"
                    + "current_message|history_actions|(?<![a-z0-9.:/])/\\w+|"
                    + "\"(?:tools?|function|arguments|role|actions)\"\\s*:");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\d.-])-?\\d+(?:\\.\\d+)?(?![\\d.])");

    private SegmentSummaries() {}

    /** An invalid answer is a repairable gap, never an empty replacement summary. */
    public static SegmentSummary parse(String text, List<PublicChatTurn> turns) {
        if (text == null || text.isBlank() || text.length() > ChatLimits.MAX_SUMMARY_CHARS) return null;
        // JsonParser enables lenient parsing (including comments). Require a single complete object.
        try (var reader = new JsonReader(new StringReader(text))) {
            var root = GSON.getAdapter(JsonObject.class).read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) return null;
            if (!root.keySet().equals(Set.of("summary", "items")) || !string(root, "summary")) return null;
            var items = root.getAsJsonArray("items");
            if (items.size() > ITEMS_PER_SEGMENT) return null;
            for (var element : items) {
                var item = element.getAsJsonObject();
                for (String key : item.keySet()) if (!FIELDS.contains(key) || !string(item, key)) return null;
            }
            var result = GSON.fromJson(root, SegmentSummary.class);
            if (!valid(result, turns)) return null;
            return new SegmentSummary(result.getSummary(), List.copyOf(result.getItems()));
        } catch (IOException | RuntimeException malformed) {
            return null;
        }
    }

    private static boolean string(JsonObject row, String key) {
        return row.get(key).isJsonPrimitive() && row.getAsJsonPrimitive(key).isString();
    }

    public static boolean safe(String value, int length) {
        return value != null && !value.isBlank() && value.length() <= length && !UNSAFE.matcher(value).find();
    }

    public static boolean safeBrief(String text) {
        return safe(text, SUMMARY_CHARS) && !text.contains("{") && !text.stripLeading().startsWith("[")
                && !text.contains("```");
    }

    public static boolean valid(SegmentSummary segment, List<PublicChatTurn> turns) {
        if (segment == null || !safeBrief(segment.getSummary())
                || segment.getItems() == null || segment.getItems().size() > ITEMS_PER_SEGMENT) return false;
        if (segment.getItems().isEmpty()) return "仅闲聊".equals(segment.getSummary());
        var byId = new HashMap<String, PublicChatTurn>();
        for (var turn : turns) if (byId.put(turn.getPlayer().getUuid(), turn) != null) return false;
        var numbers = new HashSet<String>();
        for (var item : segment.getItems()) {
            if (item == null || item.getKind() == null || !KINDS.contains(item.getKind())
                    || !safe(item.getMessageId(), 128) || !safe(item.getQuote(), QUOTE_CHARS)) return false;
            var turn = byId.get(item.getMessageId());
            if (turn == null || turn.isActionsOnly()) return false;
            boolean assistant = "assistant".equals(item.getSource());
            if (assistant ? turn.isSilent() : !"player".equals(item.getSource())) return false;
            String source = (assistant ? turn.getAssistant() : turn.getPlayer()).getText();
            if (!source.contains(item.getQuote())) return false;
            String subject = item.getSubject();
            if (subject != null && (!safe(subject, SUBJECT_CHARS) || !item.getQuote().contains(subject))) return false;
            if (subject == null && revises(item)) return false;
            var matcher = NUMBER.matcher(item.getQuote());
            while (matcher.find()) numbers.add(matcher.group());
        }
        var matcher = NUMBER.matcher(segment.getSummary());
        while (matcher.find()) if (!numbers.contains(matcher.group())) return false;
        return true;
    }

    public static boolean revises(SegmentSummary.Item item) {
        return "correction".equals(item.getKind()) || "retraction".equals(item.getKind());
    }
}
