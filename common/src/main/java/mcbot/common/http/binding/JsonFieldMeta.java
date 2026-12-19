package mcbot.common.http.binding;

/** Loader-neutral field metadata for JSON binding and schema generation. */
public record JsonFieldMeta(
        String description,
        String defaultValue,
        double minimum,
        double maximum,
        int minLength,
        int maxLength,
        String pattern) {

    public static final JsonFieldMeta NONE = new JsonFieldMeta("", "", Double.NaN, Double.NaN, 0, Integer.MAX_VALUE, "");

    public boolean hasDefault() {
        return defaultValue != null && !defaultValue.isEmpty();
    }

    public static boolean required(boolean nullable, JsonFieldMeta meta) {
        return !nullable && !meta.hasDefault();
    }

    public String descriptionOrEmpty() {
        return description == null ? "" : description;
    }

    public String defaultValueOrEmpty() {
        return defaultValue == null ? "" : defaultValue;
    }

    public String patternOrEmpty() {
        return pattern == null ? "" : pattern;
    }
}