package mcbot.agent.context;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatPlayerPlacement;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.common.spatial.LookOrientation;

/** The budget and the provider must see the same envelopes, including escaped metadata and silence. */
public final class PublicChatProjection {
    private static final Pattern LEGACY_SPEECH = Pattern.compile(
            "(?i)(?:<message>[^<>]++</message>\\s*){1," + QueryLimits.MAX_PUBLIC_MESSAGES + "}");
    private static final Pattern LEGACY_BLOCK = Pattern.compile(
            "(?i)(<message>)( *+(?:<[\\p{L}\\p{Nd}_]+>)?[^<>]*+)(</message>)");
    private static final Pattern RESERVED_TAG = Pattern.compile(
            "(?i)message|silence|lua|tool(?:_calls?|_use|_result)?|function(?:_call)?|think(?:ing)?|thoughts?"
                    + "|analysis|reasoning(?:_content)?|system|assistant|user|final");
    private static final Pattern QUOTED_ATTRIBUTE = Pattern.compile("(\\w+)=\"([^\"]*)\"");

    private PublicChatProjection() {}

    public static PublicChatLine playerLine(String id,
            String time, String text) {
        return playerLine(id, time, text, null);
    }

    public static PublicChatLine playerLine(
            String id,
            String time,
            String text,
            UUID playerUuid) {
        String sender = null;
        PublicChatPlayerPlacement placement = null;
        int separator = text.indexOf("> ");
        if (text.startsWith("<") && separator > 1) {
            String tag = text.substring(1, separator);
            int nameEnd = tag.indexOf(' ');
            sender = nameEnd < 0 ? tag : tag.substring(0, nameEnd);
            if (nameEnd >= 0) placement = parsePlacement(tag.substring(nameEnd + 1));
            text = text.substring(separator + 2);
        }
        return new PublicChatLine(id, time, sender, text, playerUuid, placement);
    }

    /** Server-thread stamp for one player utterance, including optional speech placement. */
    public static String stampPlayerLine(
            String name,
            String text,
            PublicChatPlayerPlacement placement) {
        StringBuilder line = new StringBuilder().append('<').append(name);
        if (placement != null && placement.complete()) {
            line.append(" dimension=\"").append(placement.getDimension()).append('"')
                    .append(" x=\"").append(placement.getX()).append('"')
                    .append(" y=\"").append(placement.getY()).append('"')
                    .append(" z=\"").append(placement.getZ()).append('"');
            var look = placement.getLook();
            if (look != null) {
                line.append(" yaw=\"").append(look.getYaw()).append('"')
                        .append(" pitch=\"").append(look.getPitch()).append('"');
            }
        }
        return line.append("> ").append(text).toString();
    }

    private static PublicChatPlayerPlacement parsePlacement(String attributes) {
        String dimension = null;
        Double x = null;
        Double y = null;
        Double z = null;
        Double yaw = null;
        Double pitch = null;
        var matcher = QUOTED_ATTRIBUTE.matcher(attributes);
        while (matcher.find()) {
            String key = matcher.group(1);
            String value = matcher.group(2);
            switch (key) {
                case "dimension" -> dimension = value;
                case "x" -> x = parseCoord(value);
                case "y" -> y = parseCoord(value);
                case "z" -> z = parseCoord(value);
                case "yaw" -> yaw = parseCoord(value);
                case "pitch" -> pitch = parseCoord(value);
                default -> { }
            }
        }
        if (dimension == null || x == null || y == null || z == null) return null;
        var look = yaw == null || pitch == null ? null : LookOrientation.fromAngles(yaw.floatValue(), pitch.floatValue());
        var placement = new PublicChatPlayerPlacement(dimension, x, y, z, look);
        return placement.complete() ? placement : null;
    }

    private static Double parseCoord(String value) {
        try {
            double parsed = Double.parseDouble(value);
            return Double.isFinite(parsed) ? parsed : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    /** UUID and Instant are assigned on append. Reserve their full wire lengths before any disk mutation. */
    public static ChatMessage preview(String stampedLine,
            String summary) {
        return preview(stampedLine, summary, null);
    }

    public static ChatMessage preview(
            String stampedLine,
            String summary,
            PublicChatSelfResult self) {
        return current(playerLine("00000000-0000-0000-0000-000000000000",
                "2000-01-01T00:00:00.000000000Z", stampedLine), summary, null, self);
    }

    public static ChatMessage current(PublicChatLine player,
            String summary) {
        return current(player, summary, null);
    }

    public static ChatMessage current(
            PublicChatLine player,
            String summary, String recalled) {
        return current(player, summary, recalled, null);
    }

    public static ChatMessage current(
            PublicChatLine player,
            String summary, String recalled,
            PublicChatSelfResult self) {
        var row = player(player, "current_message");
        if (self != null) row.add("self", body(self));
        if (!summary.isBlank()) row.addProperty("earlier_summary", summary);
        if (recalled != null && !recalled.isBlank()) {
            var history = JsonParser.parseString(recalled).getAsJsonArray();
            if (!history.isEmpty()) row.add("recalled_history", history);
        }
        return message("user", row.toString(), Set.of(player.getUuid()));
    }

    /** The same allowlist used by live envelopes, exposed for non-player trigger projections. */
    public static JsonObject selfBody(PublicChatSelfResult self) {
        return self == null ? null : body(self);
    }

    /** Only this allowlist enters the live envelope. History, recall and summaries use player lines. */
    private static JsonObject body(PublicChatSelfResult self) {
        var body = new JsonObject();
        body.addProperty("status", self.getStatus().name());
        if (self.getStatus() == PublicChatBinding.BOUND) {
            body.addProperty("name", self.getName());
            body.addProperty("dimension", self.getDimension());
            body.addProperty("sample_tick", self.getSampleTick());
            var position = new JsonObject();
            position.addProperty("x", self.getPosition().x());
            position.addProperty("y", self.getPosition().y());
            position.addProperty("z", self.getPosition().z());
            body.add("position", position);
        }
        return body;
    }

    public static List<ChatMessage> history(PublicChatTurn turn) {
        return history(turn, false);
    }

    public static List<ChatMessage> history(PublicChatTurn turn, boolean compact) {
        var row = historyRow(turn);
        if (compact) {
            // Terminal action references remain available. A historic direction still carries its angles.
            if (!turn.isActionsOnly() && (turn.getActions() == null || turn.getActions().isEmpty())) {
                row.remove("message_id");
            }
            if (row.has("look")) row.getAsJsonObject("look").remove("vector");
        }
        var player = turn.getPlayer();
        var user = message("user", row.toString(), eventIds(player.getUuid()));
        String text = turn.isSilent() || turn.isActionsOnly() ? "" : assistant(turn);
        if (text.isBlank()) return List.of(user);
        var assistant = turn.getAssistant();
        return List.of(user, message("assistant", speech(text), eventIds(assistant == null ? null : assistant.getUuid())));
    }

    /** Strip one copied speaker stamp, never decode entities elsewhere or change the player's own line. */
    public static String withoutSender(String text,
            String sender) {
        if (sender == null || sender.isEmpty()) return text;
        int start = 0;
        while (start < text.length() && text.charAt(start) == ' ') start++;
        boolean escaped = text.startsWith("&lt;", start);
        if (!escaped && (!text.startsWith("<", start) || RESERVED_TAG.matcher(sender).matches())) return text;
        String stamp = escaped ? "&lt;" + sender + "&gt;" : "<" + sender + ">";
        if (!text.startsWith(stamp, start)) return text;
        int end = start + stamp.length();
        if (end == text.length()) return "";
        return text.charAt(end) == ' ' ? text.substring(end + 1) : text;
    }

    private static String assistant(PublicChatTurn turn) {
        String sender = turn.getPlayer().getSender();
        String text = turn.getAssistant().getText();
        if (sender == null || (!text.contains("<" + sender + ">") && !text.contains("&lt;" + sender + "&gt;"))) {
            return text;
        }
        String body = text.strip();
        var blocks = LEGACY_BLOCK.matcher(body);
        if (blocks.lookingAt()) {
            String cleaned = blocks.replaceAll(block -> {
                String line = withoutSender(block.group(2), sender);
                return line.isBlank() ? "" : Matcher.quoteReplacement(block.group(1) + line + block.group(3));
            }).strip();
            if (cleaned.isEmpty() || LEGACY_SPEECH.matcher(cleaned).matches()) return cleaned;
        }
        return text.lines().map(line -> withoutSender(line, sender)).collect(Collectors.joining("\n"));
    }

    // The save stores one displayed message per line. Only complete legacy speech blocks can supply their own tags.
    private static String speech(String text) {
        String body = text.strip();
        if (LEGACY_SPEECH.matcher(body).matches()) return body;
        var blocks = new StringJoiner("\n");
        for (String part : body.split("\\R+", QueryLimits.MAX_PUBLIC_MESSAGES)) {
            if (part.isBlank()) continue;
            String escaped = part.replace("<", "&lt;").replace(">", "&gt;").replaceAll("\\R+", " ");
            blocks.add("<message>" + escaped + "</message>");
        }
        return blocks.toString();
    }

    public static ChatMessage summaryMessage(List<PublicChatTurn> turns) {
        var rows = new JsonArray();
        for (var turn : turns) {
            var row = historyRow(turn);
            if (!turn.isSilent() && !turn.isActionsOnly()) row.addProperty("assistant", assistant(turn));
            rows.add(row);
        }
        var data = new JsonObject();
        data.add("turns", rows);
        return message("user", data.toString());
    }

    private static JsonObject historyRow(PublicChatTurn turn) {
        if (turn.isActionsOnly()) return historyActions(turn);
        var row = player(turn.getPlayer(), "history_message");
        if (turn.isSilent()) row.addProperty("assistant_silent", true);
        PublicChatActions.project(row, turn);
        return row;
    }

    /** For unresolved requests, expose only the historical outcome and its local turn reference. */
    public static JsonObject historyActions(PublicChatTurn turn) {
        var row = new JsonObject();
        var player = turn.getPlayer();
        row.addProperty("kind", "history_actions");
        row.addProperty("sender", player.getSender());
        row.addProperty("message_id", player.getUuid());
        row.addProperty("time", player.getRecordedAt());
        PublicChatActions.project(row, turn);
        return row;
    }

    private static JsonObject player(PublicChatLine line,
            String kind) {
        var message = new JsonObject();
        message.addProperty("kind", kind);
        message.addProperty("sender", line.getSender());
        message.addProperty("message_id", line.getUuid());
        message.addProperty("time", line.getRecordedAt());
        message.addProperty("text", line.getText());
        var placement = line.getPlacement();
        if (placement != null && placement.complete()) {
            message.addProperty("dimension", placement.getDimension());
            var position = new JsonObject();
            position.addProperty("x", placement.getX());
            position.addProperty("y", placement.getY());
            position.addProperty("z", placement.getZ());
            message.add("position", position);
            var look = placement.getLook();
            if (look != null) {
                var vector = new JsonObject();
                vector.addProperty("x", look.getVector().x());
                vector.addProperty("y", look.getVector().y());
                vector.addProperty("z", look.getVector().z());
                var orientation = new JsonObject();
                orientation.addProperty("yaw", look.getYaw());
                orientation.addProperty("pitch", look.getPitch());
                orientation.add("vector", vector);
                message.add("look", orientation);
            }
        }
        return message;
    }

    private static ChatMessage message(String role, String text) {
        return message(role, text, Set.of());
    }

    private static ChatMessage message(
            String role, String text, Set<String> wireEventIds) {
        var message = new ChatMessage();
        message.setRole(role);
        message.setContent(text);
        if (wireEventIds != null && !wireEventIds.isEmpty()) message.setWireEventIds(Set.copyOf(wireEventIds));
        return message;
    }

    private static Set<String> eventIds(String uuid) {
        return uuid == null || uuid.isBlank() ? Set.of() : Set.of(uuid);
    }
}
