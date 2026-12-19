package mcbot.workspace.filesystem;

import static mcbot.workspace.file.WorkspaceFiles.MAX_ENTRIES;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.FileStat;

/** Reads select the world entry first. Only an explicit layer route can mutate instance data. */
public final class OverlayFileSystem implements WorkspaceBackend {
    private final DiskFileSystem world;
    private final DiskFileSystem instance;

    public OverlayFileSystem(DiskFileSystem world, DiskFileSystem instance) {
        this.world = world;
        this.instance = instance;
    }

    @Override
    public FileStat stat(String path) throws IOException {
        var upper = world.probe(path);
        if (upper != null) return upper;
        var lower = lowerEntry(path);
        if (lower != null) return lower;
        if (path.isEmpty()) return new FileStat(true, 0L, null);
        throw new NoSuchFileException(path);
    }

    @Override
    public List<FileEntry> list(String path) throws IOException {
        var upper = world.probe(path);
        if (upper == null) return instance == null ? world.list(path) : instance.list(path);
        if (!upper.isDirectory()) throw new NotDirectoryException(path);
        var seen = new HashSet<String>();
        var entries = world.list(path, seen);
        var lower = lowerEntry(path);
        if (lower == null || !lower.isDirectory()) return entries;
        var merged = new ArrayList<>(entries);
        merged.addAll(instance.list(path, seen));
        if (merged.size() > MAX_ENTRIES) throw WorkspaceException.limit();
        merged.sort(Comparator.comparing(FileEntry::getPath));
        return List.copyOf(merged);
    }

    @Override
    public byte[] read(String path) throws IOException {
        byte[] bytes = readIfPresent(path);
        if (bytes == null) throw new NoSuchFileException(path);
        return bytes;
    }

    @Override
    public byte[] readIfPresent(String path) throws IOException {
        if (world.probe(path) != null) return world.read(path);
        return lowerEntry(path) == null ? null : instance.read(path);
    }

    private FileStat lowerEntry(String path) throws IOException {
        if (instance == null) return null;
        try {
            return instance.probe(path);
        } catch (NotDirectoryException conflict) {
            // A world directory may replace an instance file. Its descendants then have no lower layer.
            int slash = path.lastIndexOf('/');
            var parent = slash < 0 ? null : world.probe(path.substring(0, slash));
            if (parent != null && parent.isDirectory()) return null;
            throw conflict;
        }
    }

    @Override
    public void write(String path, byte[] bytes) throws IOException {
        world.write(path, bytes);
    }

    @Override
    public void mkdir(String path) throws IOException {
        world.mkdir(path);
    }

    @Override
    public void rename(String source, String destination) throws IOException {
        if (world.probe(destination) == null && lowerEntry(destination) != null) {
            throw new FileAlreadyExistsException(destination);
        }
        world.rename(source, destination);
    }

    @Override
    public void delete(String path) throws IOException {
        world.delete(path);
    }
}
