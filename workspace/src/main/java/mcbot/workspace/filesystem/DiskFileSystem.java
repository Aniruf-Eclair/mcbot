package mcbot.workspace.filesystem;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;
import static mcbot.workspace.file.WorkspaceFiles.MAX_ENTRIES;
import static mcbot.workspace.file.WorkspaceFiles.MAX_FILE_BYTES;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import mcbot.workspace.enums.WorkspaceScope;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.VirtualPath;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.FileStat;

/** A mount under a pinned workspace. Never follow links, including during creation and renames. */
public final class DiskFileSystem implements WorkspaceBackend {
    private final Path root;
    private final Object key;
    private final String directory;
    private final WorkspaceScope scope;

    /** A save inside the game directory must not be reached by redirecting its saves/ ancestor. */
    public static void checkRoots(Path instance, Path world) {
        Path shared = instance.toAbsolutePath().normalize();
        Path save = world.toAbsolutePath().normalize();
        if (save.startsWith(shared) || shared.startsWith(save)) throw WorkspaceException.invalid();
        Path game = shared.getParent();
        if (game != null && save.startsWith(game)) {
            for (Path cursor = save.getParent(); !cursor.equals(game); cursor = cursor.getParent()) {
                if (Files.isSymbolicLink(cursor)) throw WorkspaceException.denied();
            }
        }
    }

    /** The storage provider supplies the game/save location, which may have a system alias such as /var. */
    public static Path openRoot(Path workspace) throws IOException {
        Path path = workspace.toAbsolutePath().normalize();
        Path owner = path.getParent();
        if (owner == null || Files.isSymbolicLink(owner)) throw WorkspaceException.denied();
        Files.createDirectories(owner);
        path = owner.toRealPath().resolve(path.getFileName());
        if (Files.notExists(path, NOFOLLOW_LINKS)) Files.createDirectory(path);
        if (!Files.isDirectory(path, NOFOLLOW_LINKS) || !path.toRealPath().equals(path)) {
            throw WorkspaceException.denied();
        }
        return path;
    }

    public DiskFileSystem(Path root, String directory, WorkspaceScope scope) throws IOException {
        if (scope != WorkspaceScope.WORLD && scope != WorkspaceScope.INSTANCE) throw WorkspaceException.invalid();
        this.scope = scope;
        this.root = root;
        this.key = attributes(root).fileKey();
        this.directory = VirtualPath.relative(directory);
        resolve("", false);
    }

    @Override
    public FileStat stat(String path) throws IOException {
        var stat = probe(path);
        if (stat != null) return stat;
        if (path.isEmpty()) return new FileStat(true, 0L, scope);
        throw new NoSuchFileException(path);
    }

    /** Null only for a confirmed missing path below the pinned root. A lost root is an error. */
    FileStat probe(String path) throws IOException {
        Path entry = locate(path, false);
        if (entry == null) return null;
        var attr = attributes(entry);
        return new FileStat(attr.isDirectory(), attr.isDirectory() ? 0L : attr.size(), scope);
    }

    @Override
    public List<FileEntry> list(String path) throws IOException {
        return list(path, new HashSet<>());
    }

    List<FileEntry> list(String path, Set<String> seen) throws IOException {
        Path parent = resolve(path, false);
        if (path.isEmpty() && Files.notExists(parent, NOFOLLOW_LINKS)) return List.of();
        var names = new ArrayList<FileEntry>();
        try (var children = Files.newDirectoryStream(parent)) {
            int scanned = 0;
            for (Path child : children) {
                if (++scanned > MAX_ENTRIES) throw WorkspaceException.limit();
                try {
                    String name = child.getFileName().toString();
                    // A forbidden upper entry still shadows its lower namesake.
                    if (seen.add(name) && name.equals(VirtualPath.relative(name))) {
                        attributes(child);
                        names.add(new FileEntry(name, scope));
                    }
                } catch (WorkspaceException | NoSuchFileException ignored) {
                    // Links, special files, invalid names and vanished entries are never discoverable.
                }
            }
        }
        return names.stream().sorted(Comparator.comparing(FileEntry::getPath)).toList();
    }

    @Override
    public byte[] read(String path) throws IOException {
        try (var input = Files.newInputStream(file(path), READ, NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_FILE_BYTES + 1);
            if (bytes.length > MAX_FILE_BYTES) throw WorkspaceException.limit();
            return bytes;
        }
    }

    @Override
    public void write(String path, byte[] bytes) throws IOException {
        Path target = resolve(path, true);
        Path temp = Files.createTempFile(target.getParent(), ".workspace-", ".tmp");
        try {
            try (var output = FileChannel.open(temp, WRITE, NOFOLLOW_LINKS)) {
                var buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) output.write(buffer);
                output.force(true);
            }
            Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public void mkdir(String path) throws IOException {
        Path target = resolve(path, true);
        if (Files.notExists(target, NOFOLLOW_LINKS)) Files.createDirectory(target);
        else if (!attributes(target).isDirectory()) throw new NotDirectoryException(path);
    }

    @Override
    public void rename(String source, String destination) throws IOException {
        Path original = file(source);
        Path target = resolve(destination, true);
        if (Files.exists(target, NOFOLLOW_LINKS)) throw new java.nio.file.FileAlreadyExistsException(destination);
        Files.move(original, target);
    }

    @Override
    public void delete(String path) throws IOException {
        Files.delete(file(path));
    }

    public byte[] readRange(String path, long offset, int count) throws IOException {
        try (var channel = FileChannel.open(file(path), READ, NOFOLLOW_LINKS)) {
            channel.position(offset);
            var result = ByteBuffer.allocate(count);
            while (result.hasRemaining() && channel.read(result) >= 0) {
                // A channel may return fewer bytes than requested.
            }
            return java.util.Arrays.copyOf(result.array(), result.position());
        }
    }

    public void append(String path, byte[] bytes) throws IOException {
        Files.write(resolve(path, true), bytes, WRITE, CREATE, APPEND, NOFOLLOW_LINKS);
    }

    public void archiveTo(DiskFileSystem history, String name) throws IOException {
        Path current = resolve("", false);
        if (Files.notExists(current, NOFOLLOW_LINKS)) return;
        Path destination = history.resolve(name, true);
        if (Files.exists(destination, NOFOLLOW_LINKS)) throw new java.nio.file.FileAlreadyExistsException(name);
        Files.move(current, destination, ATOMIC_MOVE);
    }

    private Path file(String path) throws IOException {
        Path entry = resolve(path, false);
        if (!attributes(entry).isRegularFile()) throw WorkspaceException.invalid();
        return entry;
    }

    private Path resolve(String path, boolean createParents) throws IOException {
        Path entry = locate(path, createParents);
        if (entry != null) return entry;
        if (path.isEmpty()) return root.resolve(directory);
        throw new NoSuchFileException(path);
    }

    private Path locate(String path, boolean createParents) throws IOException {
        try {
            if (!root.toRealPath().equals(root) || !Objects.equals(key, attributes(root).fileKey())) {
                throw WorkspaceException.denied();
            }
        } catch (NoSuchFileException missing) {
            throw new IOException("Workspace root disappeared", missing);
        }
        String relative = VirtualPath.relative(path);
        String[] parts = (relative.isEmpty() ? directory : directory + "/" + relative).split("/");
        Path cursor = root;
        for (int index = 0; index < parts.length; index++) {
            cursor = cursor.resolve(parts[index]);
            boolean last = index == parts.length - 1;
            if (Files.notExists(cursor, NOFOLLOW_LINKS)) {
                if (!createParents) return null;
                if (last) return cursor;
                Files.createDirectory(cursor);
            }
            var attr = attributes(cursor);
            if ((!last || relative.isEmpty()) && !attr.isDirectory()) throw new NotDirectoryException(relative);
            if (!cursor.toRealPath().equals(cursor)) throw WorkspaceException.denied();
        }
        return cursor;
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        var attr = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attr.isRegularFile() && !attr.isDirectory()) throw WorkspaceException.denied();
        if (attr.isRegularFile() && path.getFileSystem().supportedFileAttributeViews().contains("unix")
                && (int) Files.getAttribute(path, "unix:nlink", NOFOLLOW_LINKS) != 1) {
            throw WorkspaceException.denied();
        }
        return attr;
    }
}
