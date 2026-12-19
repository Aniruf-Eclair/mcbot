package mcbot.agent.runtime;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import mcbot.agent.constant.QueryLimits;

/** Bound tool data, including the second layer of escaping when a receipt is serialized as a message. */
final class ToolReceiptPreview {
    private static final int MAX_CORRECTION_ITEMS = 16;
    private static final String MARKER = "\n[tool output truncated]";
    private static final List<String> FIELDS = List.of(
            "success", "outcome", "ok", "error", "code", "reason_code", "status", "state", "dimension",
            "x", "y", "z", "position", "pos", "origin", "target", "count", "total",
            "id", "name", "item", "itemId", "typeKey", "action", "reason", "sampleTick");

    private ToolReceiptPreview() {}

    static String plain(String text, int limit) {
        return text.length() <= limit ? text : prefix(text, limit - MARKER.length()) + MARKER;
    }

    static String fit(String text, int charLimit, Predicate<String> fitsBudget) {
        Predicate<String> fits = candidate -> candidate.length() <= charLimit && fitsBudget.test(candidate);
        if (fits.test(text)) return text;
        JsonElement data = parse(text);
        if (data == null) {
            return longest(text, charLimit, prefix -> prefix + MARKER, fits);
        }
        JsonObject summary = new JsonObject();
        summary.addProperty("truncated", true);
        if (data.isJsonArray()) {
            summary.addProperty("count", data.getAsJsonArray().size());
            if (!fits.test(summary.toString())) summary.remove("count");
        } else {
            var source = data.getAsJsonObject();
            corrections(source, summary, fits);
            for (String key : FIELDS) {
                JsonElement value = source.get(key);
                if (value == null || value.isJsonNull()) continue;
                if (value.isJsonObject()) {
                    value = details(value.getAsJsonObject());
                    if (value.getAsJsonObject().size() == 0) continue;
                } else if (value.isJsonArray()) {
                    var coordinates = value.getAsJsonArray();
                    if (coordinates.size() != 3 || !shortValue(coordinates.get(0))
                            || !shortValue(coordinates.get(1)) || !shortValue(coordinates.get(2))) continue;
                } else if (value.getAsString().length() > charLimit) continue;
                summary.add(key, value);
                if (!fits.test(summary.toString())) summary.remove(key);
            }
            for (String key : List.of("error", "output", "message")) {
                JsonElement value = source.get(key);
                if (summary.has(key) || value == null || !value.isJsonPrimitive()
                        || !value.getAsJsonPrimitive().isString()) continue;
                summary.addProperty(key, "");
                if (!fits.test(summary.toString())) {
                    summary.remove(key);
                    continue;
                }
                return longest(value.getAsString(), charLimit, prefix -> {
                    summary.addProperty(key, prefix);
                    return summary.toString();
                }, fits);
            }
        }
        return summary.toString();
    }

    /** Retain the first correction and its effective arguments before spending room on more issues. */
    private static void corrections(JsonObject source, JsonObject summary, Predicate<String> fits) {
        if (!(source.get("issues") instanceof JsonArray issues) || issues.isEmpty()) return;
        var kept = new JsonArray();
        summary.add("issues", kept);
        for (int i = 0; i < Math.min(issues.size(), MAX_CORRECTION_ITEMS); i++) {
            if (!(issues.get(i) instanceof JsonObject issue)
                    || !shortValue(issue.get("field")) || !shortValue(issue.get("reason"))) continue;
            var detail = new JsonObject();
            detail.add("field", issue.get("field"));
            detail.add("reason", issue.get("reason"));
            kept.add(detail);
            if (!fits.test(summary.toString())) {
                kept.remove(kept.size() - 1);
                break;
            }
            if (kept.size() == 1 && source.get("applied") instanceof JsonObject applied
                    && applied.size() <= MAX_CORRECTION_ITEMS && applied.entrySet().stream().allMatch(entry ->
                    entry.getKey().length() <= QueryLimits.MAX_TOOL_DETAIL_CHARS && smallArgument(entry.getValue()))) {
                summary.add("applied", applied);
                if (!fits.test(summary.toString())) summary.remove("applied");
            }
        }
        if (kept.isEmpty()) summary.remove("issues");
    }

    private static boolean smallArgument(JsonElement value) {
        if (!(value instanceof JsonArray list)) return shortValue(value);
        if (list.size() > MAX_CORRECTION_ITEMS) return false;
        for (var item : list) if (!shortValue(item)) return false;
        return true;
    }

    /** Only project primitive details. Never serialize an unbounded object tree just to test its size. */
    private static JsonObject details(JsonObject object) {
        var result = new JsonObject();
        for (String key : FIELDS) {
            var value = object.get(key);
            if (shortValue(value)) result.add(key, value);
        }
        return result;
    }

    private static boolean shortValue(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsString().length() <= QueryLimits.MAX_TOOL_DETAIL_CHARS;
    }

    private static JsonElement parse(String text) {
        String trimmed = text.strip();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null;
        try {
            var value = JsonParser.parseString(trimmed);
            return value.isJsonObject() || value.isJsonArray() ? value : null;
        } catch (JsonParseException ignored) {
            return null;
        }
    }

    private static String longest(String text, int limit, Function<String, String> render, Predicate<String> fits) {
        int low = 0;
        int high = Math.min(text.length(), limit);
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (fits.test(render.apply(prefix(text, mid)))) low = mid;
            else high = mid - 1;
        }
        return render.apply(prefix(text, low));
    }

    private static String prefix(String text, int end) {
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }
}
