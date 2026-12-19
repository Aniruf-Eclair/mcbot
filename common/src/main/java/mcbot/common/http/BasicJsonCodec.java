package mcbot.common.http;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import mcbot.common.basic.BasicParam;
import mcbot.common.basic.BasicResult;

/**
 * MCP-side dispatch for {@link BasicParam} / {@link BasicResult} wire encoding.
 * Per-feature codecs register through {@link BasicJsonSupport}.
 */
public final class BasicJsonCodec {
    private BasicJsonCodec() {}

    public static JsonElement toJson(BasicResult value) {
        return BasicJsonSupport.result(value);
    }

    public static JsonElement toJson(BasicParam value) {
        return BasicJsonSupport.param(value);
    }

    public static JsonElement primitiveOrStructure(Object value) {
        if (value == null) return JsonNull.INSTANCE;
        if (value instanceof Boolean bool) return new JsonPrimitive(bool);
        if (value instanceof Number number) return new JsonPrimitive(number);
        if (value instanceof String text) return new JsonPrimitive(text);
        if (value instanceof JsonElement element) return element;
        return new JsonPrimitive(String.valueOf(value));
    }

    public static Object unwrap(JsonElement element) {
        if (element == null || element.isJsonNull()) return null;
        if (element instanceof JsonPrimitive primitive) {
            if (primitive.isBoolean()) return primitive.getAsBoolean();
            if (primitive.isString()) return primitive.getAsString();
            if (primitive.isNumber()) {
                var number = primitive.getAsNumber();
                double asDouble = number.doubleValue();
                if (asDouble == Math.rint(asDouble) && asDouble >= Long.MIN_VALUE && asDouble <= Long.MAX_VALUE) {
                    return number.longValue();
                }
                return asDouble;
            }
        }
        return element;
    }
}