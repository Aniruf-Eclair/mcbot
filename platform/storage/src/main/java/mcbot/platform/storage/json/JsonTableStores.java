package mcbot.platform.storage.json;

import java.nio.file.Path;
import mcbot.common.json.table.mapper.JsonTableMapper;
import mcbot.common.json.table.mapper.JsonTableMappers;
import mcbot.platform.storage.Storage;

/** Resolves JSON table mappers against the installed instance data directory or a custom path. */
public final class JsonTableStores {

    private JsonTableStores() {}

    public static <T> JsonTableMapper<T> mapper(Class<T> type) {
        return JsonTableMappers.mapper(type, Storage.require().instance().jsonTableDirectory());
    }

    public static <T> JsonTableMapper<T> mapper(Class<T> type, Path directory) {
        return JsonTableMappers.mapper(type, directory);
    }
}