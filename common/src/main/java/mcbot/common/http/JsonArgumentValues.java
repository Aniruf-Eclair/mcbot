package mcbot.common.http;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/** Reads scalar JSON parameters and converts argument objects to ordinary Java values. */
public final class JsonArgumentValues {
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private final BiFunction<String, Throwable, ? extends RuntimeException> invalidArgument;

    public JsonArgumentValues(BiFunction<String, Throwable, ? extends RuntimeException> invalidArgument) {
        this.invalidArgument = invalidArgument;
    }

    public boolean flag(JsonObject args, String key) {
        var value = args.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())
            throw invalidArgument("Expected boolean " + key);
        return value.getAsBoolean();
    }

    public double number(JsonObject args, String key, double min, double max) {
        return boundedDecimal(args, key, min, max).doubleValue();
    }

    public int wholeInt(JsonObject args, String key, double min, double max, String invalidWhole) {
        var number = boundedDecimal(args, key, min, max);
        try { return number.intValueExact(); }
        catch (ArithmeticException invalid) { throw invalidArgument.apply(invalidWhole, invalid); }
    }

    public long wholeLong(JsonElement value, String key) {
        var number = decimal(value, key);
        try { return number.longValueExact(); }
        catch (ArithmeticException invalid) { throw invalidArgument.apply("Expected whole number " + key, invalid); }
    }

    public RuntimeException invalidArgument(String message) {
        return invalidArgument.apply(message, null);
    }

    private BigDecimal boundedDecimal(JsonObject args, String key, double min, double max) {
        var number = decimal(args == null ? null : args.get(key), key);
        if (number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0)
            throw invalidArgument("Invalid " + key);
        return number;
    }

    private BigDecimal decimal(JsonElement value, String key) {
        if (value == null || !value.isJsonPrimitive())
            throw invalidArgument("Expected numeric " + key);
        var primitive = value.getAsJsonPrimitive();
        try { return decimal(primitive.isNumber() ? primitive.getAsNumber() : primitive.isString() ? primitive.getAsString() : null); }
        catch (NumberFormatException invalid) {
            throw invalidArgument.apply((primitive.isNumber() ? "Invalid " : "Expected numeric ") + key, invalid);
        }
    }

    public static BigDecimal decimal(Object value) {
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof Number number) return new BigDecimal(number.toString());
        if (value instanceof String text) {
            var literal = text.strip();
            if (DECIMAL.matcher(literal).matches()) return new BigDecimal(literal);
        }
        throw new NumberFormatException("Expected a decimal number");
    }

    public static Map<String, Object> toMap(JsonObject object) {
        if (object == null) return Map.of();
        var out = new LinkedHashMap<String, Object>();
        for (var entry : object.entrySet())
            out.put(entry.getKey(), toJavaValue(entry.getValue()));
        return out;
    }

    private static Object toJavaValue(JsonElement element) {
        if (element == null || element.isJsonNull()) return null;
        if (element.isJsonObject()) return toMap(element.getAsJsonObject());
        if (element.isJsonArray()) {
            var items = new ArrayList<Object>();
            for (var item : element.getAsJsonArray()) items.add(toJavaValue(item));
            return items;
        }
        var primitive = element.getAsJsonPrimitive();
        if (primitive.isBoolean()) return primitive.getAsBoolean();
        if (primitive.isNumber()) return primitive.getAsNumber();
        return primitive.getAsString();
    }
}
