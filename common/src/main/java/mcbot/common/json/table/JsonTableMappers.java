package mcbot.common.json.table;

import java.nio.file.Path;

/**
 * @deprecated Use {@link mcbot.common.json.table.mapper.JsonTableMappers}.
 */
@Deprecated
public final class JsonTableMappers {

    private JsonTableMappers() {}

    public static <T> JsonTableMapper<T> mapper(Class<T> type, Path dataDirectory) {
        return mcbot.common.json.table.mapper.JsonTableMappers.mapper(type, dataDirectory);
    }

    static void clearCacheForTests() {
        mcbot.common.json.table.mapper.JsonTableMappers.clearCacheForTests();
    }
}