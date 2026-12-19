package mcbot.common.compat;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.function.BiFunction;

/** Read one protocol envelope without losing duplicate keys or rounding numeric arguments. */
public final class ToolJson {
    private static final int MAX_DEPTH = 64;
    private static final TypeAdapter<JsonElement> SCALAR = new Gson().getAdapter(JsonElement.class);

    private ToolJson() {}

    public static JsonObject readObject(String raw, BiFunction<String, Throwable, ? extends RuntimeException> invalid) {
        try {
            if (read(raw, false) instanceof JsonObject object) return object;
            throw new IOException("Expected an object");
        } catch (IOException | IllegalStateException | NumberFormatException e) {
            throw invalid.apply("Expected a single JSON object with unique keys", e);
        }
    }

    static JsonElement read(String raw, boolean allowTrailingCommas) throws IOException {
        var input = checkedInput(raw, allowTrailingCommas);
        try (var reader = new JsonReader(new StringReader(input))) {
            var result = read(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Trailing JSON content");
            return result;
        }
    }

    /**
     * Gson 2.10 still accepts mixed-case literals, raw controls and non-JSON escapes in strict mode.
     * Only an encoded argument may also drop a comma just before a closing delimiter.
     */
    private static String checkedInput(String raw, boolean allowTrailingCommas) throws IOException {
        if (raw == null) throw new IOException("Missing JSON");
        StringBuilder fixed = null;
        int start = 0;
        boolean quoted = false;
        char previous = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (quoted) {
                if (c < ' ') throw new IOException("Unescaped JSON control character");
                if (c == '\\') {
                    if (++i == raw.length() || "\"\\/bfnrtu".indexOf(raw.charAt(i)) < 0)
                        throw new IOException("Invalid JSON escape");
                } else if (c == '"') quoted = false;
                continue;
            }
            if (c >= 'A' && c <= 'Z' && !(c == 'E' && i > 0 && Character.isDigit(raw.charAt(i - 1))))
                throw new IOException("Invalid JSON literal");
            if (c == '"') quoted = true;
            if (!allowTrailingCommas || Character.isWhitespace(c)) continue;
            if (c == ',' && previous != '[' && previous != '{' && previous != ',') {
                int next = i + 1;
                while (next < raw.length() && Character.isWhitespace(raw.charAt(next))) next++;
                if (next < raw.length() && (raw.charAt(next) == ']' || raw.charAt(next) == '}')) {
                    if (fixed == null) fixed = new StringBuilder(raw.length());
                    fixed.append(raw, start, i);
                    start = i + 1;
                }
            }
            previous = c;
        }
        return fixed == null ? raw : fixed.append(raw, start, raw.length()).toString();
    }

    private static JsonElement read(JsonReader reader, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("JSON nesting exceeds limit");
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                var object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) throw new IOException("Duplicate JSON key");
                    object.add(name, read(reader, depth + 1));
                }
                reader.endObject();
                return object;
            }
            case BEGIN_ARRAY -> {
                var array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(read(reader, depth + 1));
                reader.endArray();
                return array;
            }
            case STRING, NUMBER, BOOLEAN, NULL -> { return SCALAR.read(reader); }
            default -> throw new IOException("Missing JSON value");
        }
    }
}
