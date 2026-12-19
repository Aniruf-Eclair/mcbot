package mcbot.common.json.table.mapper;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Factory for {@link JsonTableMapper} instances (one JSON file per entity type). */
public final class JsonTableMappers {

    private static final ConcurrentMap<CacheKey, FileJsonTableMapper<?>> CACHE =
            new ConcurrentHashMap<>();

    private JsonTableMappers() {}

    public static <T> mcbot.common.json.table.JsonTableMapper<T> mapper(Class<T> type, Path dataDirectory) {
        return fileMapper(type, dataDirectory);
    }

    /** Seeds a new table. An existing file, even an empty or malformed one, is left untouched. */
    public static <T> boolean createIfMissing(Class<T> type, Path dataDirectory, T initialRow) {
        return fileMapper(type, dataDirectory).createIfMissing(initialRow);
    }

    private static <T> FileJsonTableMapper<T> fileMapper(Class<T> type, Path dataDirectory) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(dataDirectory, "dataDirectory");
        Path normalized = dataDirectory.toAbsolutePath().normalize();
        CacheKey key = new CacheKey(type, normalized);
        @SuppressWarnings("unchecked")
        FileJsonTableMapper<T> mapper =
                (FileJsonTableMapper<T>) CACHE.computeIfAbsent(
                        key, k -> new FileJsonTableMapper<>(type, normalized));
        return mapper;
    }

    /** Clears the mapper cache (tests only). */
    public static void clearCacheForTests() {
        CACHE.clear();
    }

    private record CacheKey(Class<?> type, Path directory) {}
}
