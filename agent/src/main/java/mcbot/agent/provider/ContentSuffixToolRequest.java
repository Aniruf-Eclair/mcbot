package mcbot.agent.provider;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Set;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.common.compat.StructuredArguments;

/** Promotes a trailing {@code tool_request} JSON envelope from assistant text when native tool_calls are absent. */
final class ContentSuffixToolRequest {

    private static final Set<String> ALLOWED_KEYS = Set.of("kind", "name", "arguments", "time");
    private static final String JSON_FENCE = "```json";
    private static final String END_FENCE = "```";

    private ContentSuffixToolRequest() {}

    static void tryPromote(CompletionResult result) {
        if (result == null || result.getToolCalls() != null && !result.getToolCalls().isEmpty()) {
            return;
        }
        String text = result.getText();
        if (text == null || text.isEmpty()) {
            return;
        }
        ParsedSuffix parsed = parseSuffix(text);
        if (parsed == null) {
            return;
        }
        JsonObject envelope = parsed.envelope;
        if (!isAllowedEnvelope(envelope)) {
            return;
        }
        JsonElement name = envelope.get("name");
        if (!(name instanceof JsonPrimitive primitive) || !primitive.isString() || primitive.getAsString().isBlank()) {
            return;
        }
        JsonObject arguments;
        try {
            arguments = envelope.has("arguments")
                    ? StructuredArguments.decodeObject(envelope.get("arguments"), ignored -> new IllegalArgumentException())
                    : new JsonObject();
        } catch (RuntimeException ignored) {
            return;
        }
        try {
            ProviderHttpSupport.addCall(result, null, name, arguments);
        } catch (RuntimeException ignored) {
            return;
        }
        result.setText(parsed.prefix);
    }

    private static boolean isAllowedEnvelope(JsonObject envelope) {
        for (String key : envelope.keySet()) {
            if (!ALLOWED_KEYS.contains(key)) {
                return false;
            }
        }
        JsonElement kind = envelope.get("kind");
        return kind instanceof JsonPrimitive primitive && primitive.isString()
                && "tool_request".equals(primitive.getAsString());
    }

    private static ParsedSuffix parseSuffix(String text) {
        String trimmed = text.stripTrailing();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.endsWith(END_FENCE)) {
            ParsedSuffix fenced = parseFencedSuffix(trimmed);
            if (fenced != null) {
                return fenced;
            }
        }
        return parseRawObjectSuffix(trimmed);
    }

    private static ParsedSuffix parseFencedSuffix(String trimmed) {
        int searchFrom = trimmed.length();
        while (searchFrom > 0) {
            int fenceStart = trimmed.lastIndexOf(JSON_FENCE, searchFrom - 1);
            if (fenceStart < 0) {
                return null;
            }
            String fencePart = trimmed.substring(fenceStart);
            int prefixEnd = fenceStart;
            if (!isSingleJsonFence(fencePart)) {
                searchFrom = fenceStart;
                continue;
            }
            String inner = fenceInner(fencePart);
            JsonObject envelope = readObject(inner);
            if (envelope == null) {
                return null;
            }
            String prefix = trimmed.substring(0, prefixEnd).stripTrailing();
            return new ParsedSuffix(prefix, envelope);
        }
        return null;
    }

    private static ParsedSuffix parseRawObjectSuffix(String trimmed) {
        for (int brace = trimmed.lastIndexOf('{'); brace >= 0; brace = trimmed.lastIndexOf('{', brace - 1)) {
            JsonObject envelope = readObject(trimmed.substring(brace));
            if (envelope != null) {
                String prefix = trimmed.substring(0, brace).stripTrailing();
                return new ParsedSuffix(prefix, envelope);
            }
        }
        return null;
    }

    private static boolean isSingleJsonFence(String fencePart) {
        int prefix = JSON_FENCE.length();
        if (fencePart.length() <= prefix + END_FENCE.length()) {
            return false;
        }
        if (!fencePart.regionMatches(true, 0, JSON_FENCE, 0, prefix)) {
            return false;
        }
        if (!Character.isWhitespace(fencePart.charAt(prefix))) {
            return false;
        }
        return fencePart.endsWith(END_FENCE);
    }

    private static String fenceInner(String fencePart) {
        int prefix = JSON_FENCE.length();
        return fencePart.substring(prefix, fencePart.length() - END_FENCE.length()).strip();
    }

    private static JsonObject readObject(String raw) {
        try {
            JsonElement element = JsonParser.parseString(raw.strip());
            if (element.isJsonObject()) {
                return element.getAsJsonObject();
            }
        } catch (RuntimeException ignored) {
            // suffix promotion is best-effort
        }
        return null;
    }

    private record ParsedSuffix(String prefix, JsonObject envelope) {}
}