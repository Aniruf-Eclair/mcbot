package mcbot.common.json.table;

/**
 * @deprecated Use {@link mcbot.common.json.table.mapper.JsonTableNames}.
 */
@Deprecated
public final class JsonTableNames {

    private JsonTableNames() {}

    public static String fileNameFor(Class<?> entityType) {
        return mcbot.common.json.table.mapper.JsonTableNames.fileNameFor(entityType);
    }

    public static String stemFor(Class<?> entityType) {
        return mcbot.common.json.table.mapper.JsonTableNames.stemFor(entityType);
    }

    public static String toSnakeCase(String name) {
        return mcbot.common.json.table.mapper.JsonTableNames.toSnakeCase(name);
    }
}