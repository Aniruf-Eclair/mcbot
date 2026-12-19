package mcbot.common.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Coerces JSON tool arguments toward a JSON Schema shape with fuzzy field names and scalar spelling.
 * Subclass in {@code mod/<module>/compat/} to override hooks; default behavior matches production MCP/Lua.
 */
public abstract class JsonArgumentNormalizer {
  protected JsonNameMatcher nameMatcher() {
    return DefaultJsonNameMatcher.INSTANCE;
  }

  /** Applied once after recursive normalize; default is identity. */
  protected JsonElement postNormalize(JsonElement original, JsonElement normalized) {
    return normalized;
  }

  protected JsonElement coerceBoolean(JsonElement value) {
    return DefaultJsonArgumentNormalizer.defaultCoerceBoolean(value, nameMatcher());
  }

  protected JsonElement coerceNumber(JsonElement value, boolean whole) {
    return DefaultJsonArgumentNormalizer.defaultCoerceNumber(value, whole);
  }

  protected JsonElement coerceString(JsonElement value, JsonElement choices) {
    return DefaultJsonArgumentNormalizer.defaultCoerceString(value, choices, nameMatcher());
  }

  public final JsonElement normalize(JsonObject schema, JsonElement arguments,
                                     Function<String, ? extends RuntimeException> invalid, Consumer<String> corrected) {
    var structured = StructuredArguments.normalize(schema, arguments, invalid, corrected);
    var normalized = DefaultJsonArgumentNormalizer.normalizeTree(this, schema, structured, "", corrected);
    return postNormalize(arguments, normalized);
  }
}