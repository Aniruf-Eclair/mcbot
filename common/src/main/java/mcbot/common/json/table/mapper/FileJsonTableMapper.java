package mcbot.common.json.table.mapper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import mcbot.common.exception.CommonException;
import mcbot.common.json.table.query.JsonPage;
import mcbot.common.json.table.query.JsonPageQuery;
import mcbot.common.json.table.query.JsonQuery;

/** File-backed {@link JsonTableMapper} with per-file locking and Gson pretty-print JSON arrays. */
public final class FileJsonTableMapper<T> implements mcbot.common.json.table.JsonTableMapper<T> {

    private final JsonTableEntityMeta<T> meta;
    private final Path filePath;
    private final Gson gson;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Type listType;

    FileJsonTableMapper(Class<T> type, Path dataDirectory) {
        this.meta = JsonTableEntityMeta.of(type);
        this.filePath = dataDirectory.resolve(JsonTableNames.fileNameFor(type));
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        this.listType = TypeToken.getParameterized(List.class, type).getType();
    }

    boolean createIfMissing(T initialRow) {
        lock.writeLock().lock();
        try {
            if (Files.exists(filePath, LinkOption.NOFOLLOW_LINKS)) return false;
            requireId(initialRow);
            saveUnlocked(List.of(initialRow), false);
            return true;
        } catch (FileAlreadyExistsException race) {
            return false;
        } catch (IOException ex) {
            throw ioError("create", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void insert(T row) {
        lock.writeLock().lock();
        try {
            List<T> rows = loadUnlocked();
            Object id = requireId(row);
            assertNoDuplicate(rows, id, null);
            rows.add(row);
            saveUnlocked(rows);
        } catch (IOException ex) {
            throw ioError("write", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void update(T row) {
        lock.writeLock().lock();
        try {
            List<T> rows = loadUnlocked();
            Object id = requireId(row);
            int index = indexOfId(rows, id);
            if (index < 0) {
                throw notFound(id);
            }
            rows.set(index, row);
            saveUnlocked(rows);
        } catch (IOException ex) {
            throw ioError("write", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void deleteById(Object id) {
        lock.writeLock().lock();
        try {
            List<T> rows = loadUnlocked();
            int index = indexOfId(rows, id);
            if (index < 0) {
                throw notFound(id);
            }
            rows.remove(index);
            saveUnlocked(rows);
        } catch (IOException ex) {
            throw ioError("write", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void delete(T row) {
        deleteById(requireId(row));
    }

    @Override
    public void deleteByIds(Collection<?> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        lock.writeLock().lock();
        try {
            List<T> rows = loadUnlocked();
            Set<Object> idSet = new HashSet<>(ids);
            for (Object id : idSet) {
                if (indexOfId(rows, id) < 0) {
                    throw notFound(id);
                }
            }
            rows.removeIf(row -> idSet.contains(meta.idValue(row)));
            saveUnlocked(rows);
        } catch (IOException ex) {
            throw ioError("write", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public T selectById(Object id) {
        lock.readLock().lock();
        try {
            List<T> rows = loadUnlocked();
            int index = indexOfId(rows, id);
            return index < 0 ? null : rows.get(index);
        } catch (IOException ex) {
            throw ioError("read", ex);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public List<T> query(JsonQuery query) {
        lock.readLock().lock();
        try {
            return List.copyOf(filterRows(loadUnlocked(), query));
        } catch (IOException ex) {
            throw ioError("read", ex);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public JsonPage<T> queryPage(JsonPageQuery pageQuery) {
        lock.readLock().lock();
        try {
            List<T> matches = filterRows(loadUnlocked(), pageQuery.query());
            long total = matches.size();
            int page = pageQuery.page();
            int size = pageQuery.size();
            int offset = (page - 1) * size;
            if (offset >= matches.size()) {
                return new JsonPage<>(List.of(), total, page, size);
            }
            int end = Math.min(offset + size, matches.size());
            return new JsonPage<>(matches.subList(offset, end), total, page, size);
        } catch (IOException ex) {
            throw ioError("read", ex);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void insertList(List<T> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        lock.writeLock().lock();
        try {
            List<T> existing = loadUnlocked();
            for (T row : rows) {
                Object id = requireId(row);
                assertNoDuplicate(existing, id, null);
                existing.add(row);
            }
            saveUnlocked(existing);
        } catch (IOException ex) {
            throw ioError("write", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void updateList(List<T> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        lock.writeLock().lock();
        try {
            List<T> existing = loadUnlocked();
            for (T row : rows) {
                Object id = requireId(row);
                int index = indexOfId(existing, id);
                if (index < 0) {
                    throw notFound(id);
                }
                existing.set(index, row);
            }
            saveUnlocked(existing);
        } catch (IOException ex) {
            throw ioError("write", ex);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void deleteList(List<T> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<Object> ids = new ArrayList<>(rows.size());
        for (T row : rows) {
            ids.add(requireId(row));
        }
        deleteByIds(ids);
    }

    private List<T> filterRows(List<T> rows, JsonQuery query) {
        List<T> matches = new ArrayList<>();
        for (T row : rows) {
            if (meta.matches(row, query)) {
                matches.add(row);
            }
        }
        return matches;
    }

    private List<T> loadUnlocked() throws IOException {
        if (!Files.exists(filePath)) {
            return new ArrayList<>();
        }
        String json = Files.readString(filePath, StandardCharsets.UTF_8);
        if (json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<T> parsed = gson.fromJson(json, listType);
            if (parsed == null) {
                throw invalidJson("JSON root must be an array");
            }
            return new ArrayList<>(parsed);
        } catch (JsonSyntaxException ex) {
            throw invalidJson(ex.getMessage(), ex);
        }
    }

    private void saveUnlocked(List<T> rows) throws IOException {
        saveUnlocked(rows, true);
    }

    private void saveUnlocked(List<T> rows, boolean replace) throws IOException {
        if (filePath.getParent() != null) {
            Files.createDirectories(filePath.getParent());
        }
        String json = gson.toJson(rows) + "\n";
        Path parent = filePath.getParent() != null ? filePath.getParent() : Path.of(".");
        Path temp = Files.createTempFile(parent, filePath.getFileName().toString() + ".", ".tmp");
        try {
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            if (!replace) {
                // ATOMIC_MOVE may replace an existing target. Linking publishes a complete file exclusively.
                try {
                    Files.createLink(filePath, temp);
                } catch (FileAlreadyExistsException race) {
                    throw race;
                } catch (UnsupportedOperationException | FileSystemException noHardLinks) {
                    Files.copy(temp, filePath);
                }
                return;
            }
            try {
                Files.move(temp, filePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, filePath, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private Object requireId(T row) {
        Object id = meta.idValue(row);
        if (id == null) {
            throw new CommonException("common.json_table.null_id", "Primary key value must not be null");
        }
        return id;
    }

    private int indexOfId(List<T> rows, Object id) {
        for (int i = 0; i < rows.size(); i++) {
            if (Objects.equals(id, meta.idValue(rows.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    private void assertNoDuplicate(List<T> rows, Object id, T ignore) {
        for (T row : rows) {
            if (row == ignore) {
                continue;
            }
            if (Objects.equals(id, meta.idValue(row))) {
                throw new CommonException(
                        "common.json_table.duplicate_id",
                        "Duplicate id '" + id + "' in " + meta.type().getSimpleName());
            }
        }
    }

    private CommonException notFound(Object id) {
        return new CommonException(
                "common.json_table.not_found",
                "No row with id '" + id + "' in " + meta.type().getSimpleName());
    }

    private CommonException invalidJson(String detail) {
        return new CommonException(
                "common.json_table.invalid_json",
                "Invalid JSON in " + filePath + ": " + detail);
    }

    private CommonException invalidJson(String detail, Throwable cause) {
        return new CommonException(
                "common.json_table.invalid_json",
                "Invalid JSON in " + filePath + ": " + detail,
                cause);
    }

    private CommonException ioError(String operation, IOException ex) {
        return new CommonException(
                "common.json_table.io_error",
                "Failed to " + operation + " " + filePath,
                ex);
    }
}
