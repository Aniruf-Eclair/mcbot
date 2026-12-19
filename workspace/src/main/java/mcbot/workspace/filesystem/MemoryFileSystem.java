package mcbot.workspace.filesystem;

import static mcbot.workspace.enums.WorkspaceScope.MEMORY;
import static mcbot.workspace.file.WorkspaceFiles.MAX_ENTRIES;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.FileStat;

/** One bounded, session-owned temporary mount. Null values denote directories. */
public final class MemoryFileSystem implements WorkspaceBackend {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private final Map<String, byte[]> entries = new HashMap<>();
    private int size;

    public MemoryFileSystem() {
        entries.put("", null);
    }

    @Override
    public FileStat stat(String path) throws IOException {
        if (!entries.containsKey(path)) throw new NoSuchFileException(path);
        byte[] bytes = entries.get(path);
        return new FileStat(bytes == null, bytes == null ? 0L : bytes.length, MEMORY);
    }

    @Override
    public List<FileEntry> list(String path) throws IOException {
        if (!stat(path).isDirectory()) throw new NotDirectoryException(path);
        String prefix = path.isEmpty() ? "" : path + "/";
        return entries.keySet().stream()
                .filter(key -> key.startsWith(prefix) && key.length() > prefix.length()
                        && key.indexOf('/', prefix.length()) < 0)
                .sorted().map(key -> new FileEntry(key.substring(prefix.length()), MEMORY)).toList();
    }

    @Override
    public byte[] read(String path) throws IOException {
        if (stat(path).isDirectory()) throw WorkspaceException.invalid();
        return entries.get(path);
    }

    @Override
    public void write(String path, byte[] bytes) throws IOException {
        byte[] old = entries.get(path);
        if (old == null && entries.containsKey(path)) throw WorkspaceException.invalid();
        int next = size + bytes.length - (old == null ? 0 : old.length);
        if (next > MAX_BYTES) throw WorkspaceException.limit();
        prepare(path);
        entries.put(path, bytes);
        size = next;
    }

    @Override
    public void mkdir(String path) throws IOException {
        if (entries.get(path) != null) throw new FileAlreadyExistsException(path);
        prepare(path);
        entries.put(path, null);
    }

    @Override
    public void rename(String source, String destination) throws IOException {
        byte[] value = read(source);
        if (entries.containsKey(destination)) throw new FileAlreadyExistsException(destination);
        prepare(destination);
        entries.remove(source);
        entries.put(destination, value);
    }

    @Override
    public void delete(String path) throws IOException {
        size -= read(path).length;
        entries.remove(path);
    }

    private void prepare(String path) throws IOException {
        for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
            String parent = path.substring(0, slash);
            if (entries.get(parent) != null) throw new NotDirectoryException(parent);
            reserve(parent);
            entries.put(parent, null);
        }
        reserve(path);
    }

    private void reserve(String path) {
        if (entries.size() > MAX_ENTRIES && !entries.containsKey(path)) throw WorkspaceException.limit();
    }
}
