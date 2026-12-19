package mcbot.common.json.table.mapper;

import mcbot.common.json.table.annotation.JsonTable;

/** File naming helpers for JSON table entities. */
public final class JsonTableNames {

    private JsonTableNames() {}

    public static String fileNameFor(Class<?> entityType) {
        return stemFor(entityType) + ".json";
    }

    public static String stemFor(Class<?> entityType) {
        String fromAnnotation = stemFromJsonTableAnnotation(entityType);
        if (fromAnnotation != null) {
            return fromAnnotation;
        }
        return toSnakeCase(entityType.getSimpleName());
    }

    private static String stemFromJsonTableAnnotation(Class<?> entityType) {
        JsonTable table = entityType.getAnnotation(JsonTable.class);
        if (table != null && table.value() != null && !table.value().isBlank()) {
            return table.value().trim();
        }
        mcbot.common.json.table.JsonTable legacy = entityType.getAnnotation(mcbot.common.json.table.JsonTable.class);
        if (legacy != null && legacy.value() != null && !legacy.value().isBlank()) {
            return legacy.value().trim();
        }
        return null;
    }

    /** PascalCase / camelCase class names → snake_case (e.g. {@code DemoWidget} → {@code demo_widget}). */
    public static String toSnakeCase(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        StringBuilder out = new StringBuilder(name.length() + 4);
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    out.append('_');
                }
                out.append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}