package mcbot.workspace.session;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.workspace.enums.WorkspaceDirectory.SANDBOX;
import static mcbot.workspace.enums.WorkspaceDirectory.TEMP;
import static mcbot.workspace.enums.WorkspaceScope.INSTANCE;
import static mcbot.workspace.enums.WorkspaceScope.OVERLAY;
import static mcbot.workspace.enums.WorkspaceScope.WORLD;
import static mcbot.workspace.mount.MountTable.INSTANCE_PREFIX;
import static mcbot.workspace.mount.MountTable.WORLD_PREFIX;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.PrivateWorkspaceFiles;
import mcbot.workspace.file.VirtualPath;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.FileStat;
import mcbot.workspace.file.domain.ReadRangeParam;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.filesystem.DiskFileSystem;
import mcbot.workspace.filesystem.MemoryFileSystem;
import mcbot.workspace.filesystem.OverlayFileSystem;
import mcbot.workspace.filesystem.WorkspaceBackend;
import mcbot.workspace.mount.MountTable;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;

/** One server-owned capability issuer. All accesses, including close, serialize on this session. */
public final class WorkspaceSession implements AutoCloseable {
    private static final WorkspaceOptions DEFAULTS = new WorkspaceOptions(Map.of(), List.of());
    private final Storage.Binding binding;
    private final MountTable mounts;
    private final Map<String, WorkspaceBackend> backends = new HashMap<>();
    private final Map<WorkspaceCaller, WorkspaceBackend> temporary = new HashMap<>();
    private boolean closed;

    public static WorkspaceSession openCurrent() {
        return openCurrent(DEFAULTS);
    }

    /** Production entry. A new Storage installation immediately retires handles from this binding. */
    public static WorkspaceSession openCurrent(WorkspaceOptions options) {
        var active = Storage.binding();
        var roots = active.roots();
        return new WorkspaceSession(active, roots.instance().workspaceDirectory(),
                roots.world().agentWorkspaceDirectory(), options);
    }

    /** Isolated hosts with explicit lifetimes must close this session before switching worlds. */
    public static WorkspaceSession open(StorageRoots roots) {
        return open(roots, DEFAULTS);
    }

    public static WorkspaceSession open(StorageRoots roots, WorkspaceOptions options) {
        return new WorkspaceSession(null, roots.instance().workspaceDirectory(),
                roots.world().agentWorkspaceDirectory(), options);
    }

    /** For hosts already bound to WorldStorage.agentWorkspaceDirectory(), with no instance access. */
    public static WorkspaceSession openWorld(Path workspaceDirectory) {
        return openWorld(workspaceDirectory, DEFAULTS);
    }

    /** No instance layer is available in this host. Overlay mounts keep their logical and /world paths. */
    public static WorkspaceSession openWorld(Path workspaceDirectory, WorkspaceOptions options) {
        return new WorkspaceSession(null, null, workspaceDirectory, options);
    }

    private WorkspaceSession(Storage.Binding binding, Path instance, Path world, WorkspaceOptions options) {
        this.binding = binding;
        mounts = new MountTable(instance != null, options);
        run(() -> {
            if (instance != null) DiskFileSystem.checkRoots(instance, world);
            Path persistent = instance == null ? null : DiskFileSystem.openRoot(instance);
            Path save = DiskFileSystem.openRoot(world);
            if (persistent != null && (save.startsWith(persistent) || persistent.startsWith(save))) {
                throw WorkspaceException.invalid();
            }
            for (var mount : mounts.entries()) {
                if (mount.getPath().equals(TEMP.getPath())) continue;
                var backend = switch (mount.getScope()) {
                    case MEMORY -> new MemoryFileSystem();
                    case INSTANCE -> new DiskFileSystem(persistent, mount.getDirectory(), INSTANCE);
                    case WORLD -> new DiskFileSystem(save, mount.getDirectory(), WORLD);
                    case OVERLAY -> overlay(mount, persistent, save);
                };
                backends.put(mount.getPath(), backend);
            }
            backends.get(SANDBOX.getPath()).mkdir("");
            return null;
        });
    }

    private OverlayFileSystem overlay(MountSpec mount, Path persistent, Path save) throws IOException {
        var world = new DiskFileSystem(save, mount.getDirectory(), WORLD);
        var instance = persistent == null ? null : new DiskFileSystem(persistent, mount.getDirectory(), INSTANCE);
        backends.put(WORLD_PREFIX + mount.getPath(), world);
        if (instance != null) backends.put(INSTANCE_PREFIX + mount.getPath(), instance);
        return new OverlayFileSystem(world, instance);
    }

    public synchronized WorkspaceFiles files(WorkspaceCaller caller) {
        checkOpen();
        return new BoundFiles(Objects.requireNonNull(caller));
    }

    /** Give only to a trusted module, never to a tool controller. */
    public synchronized PrivateWorkspaceFiles moduleFiles(String owner) {
        checkOpen();
        return new ModuleFiles(WorkspaceCaller.module(owner));
    }

    private void checkOpen() {
        if (closed || binding != null && !binding.isCurrent()) {
            throw new WorkspaceException("closed", "Workspace session is closed");
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        temporary.clear();
        backends.clear();
    }

    @FunctionalInterface
    private interface Operation<T> {
        T execute() throws IOException;
    }

    private synchronized <T> T run(Operation<T> operation) {
        checkOpen();
        try {
            return operation.execute();
        } catch (DirectoryIteratorException error) {
            throw WorkspaceException.io(error.getCause());
        } catch (IOException error) {
            throw WorkspaceException.io(error);
        } catch (InvalidPathException | SecurityException error) {
            throw WorkspaceException.io(new IOException(error));
        }
    }

    private class BoundFiles implements WorkspaceFiles {
        private final WorkspaceCaller caller;
        private boolean released;

        private BoundFiles(WorkspaceCaller caller) {
            this.caller = caller;
        }

        @Override
        public void close() {
            synchronized (WorkspaceSession.this) {
                released = true;
            }
        }

        final <T> T run(Operation<T> operation) {
            return WorkspaceSession.this.run(() -> {
                if (released) throw new WorkspaceException("closed", "Workspace handle is closed");
                return operation.execute();
            });
        }

        @Override
        public void checkOpen() {
            run(() -> null);
        }

        @Override
        public FileStat stat(String path) {
            return run(() -> {
                String name = VirtualPath.normalize(path);
                var mount = mounts.resolve(caller, name, false);
                if (mount != null) return backend(mount).stat(relative(mount, name));
                mounts.children(caller, name);
                return new FileStat(true, 0L, null);
            });
        }

        @Override
        public List<FileEntry> listDetailed(String path) {
            return run(() -> {
                String name = VirtualPath.normalize(path);
                var mount = mounts.resolve(caller, name, false);
                if (mount != null) {
                    return backend(mount).list(relative(mount, name)).stream()
                            .map(child -> new FileEntry(name + "/" + child.getPath(), child.getSource())).toList();
                }
                var entries = new ArrayList<FileEntry>();
                for (var child : mounts.children(caller, name)) {
                    var target = mounts.resolve(caller, child, false);
                    var source = target == null ? null : target.getScope();
                    if (source == OVERLAY) source = backend(target).stat("").getSource();
                    entries.add(new FileEntry(child, source));
                }
                return List.copyOf(entries);
            });
        }

        @Override
        public String read(String path) {
            return run(() -> {
                var entry = new Entry(path, false);
                var bytes = backend(entry.mount).read(entry.file());
                return MountTable.isOverlay(entry.mount) ? decode(bytes).toString() : new String(bytes, UTF_8);
            });
        }

        @Override
        public void write(WriteParam param) {
            run(() -> {
                var entry = new Entry(param.getPath(), true);
                backend(entry.mount).write(entry.file(), encode(param.getContent()));
                return null;
            });
        }

        @Override
        public void appendText(WriteParam param) {
            run(() -> {
                var entry = new Entry(param.getPath(), true);
                var store = backend(entry.mount);
                var path = entry.file();
                var addition = encode(param.getContent());
                byte[] original = store.readIfPresent(path);
                if (original == null) {
                    store.write(path, addition);
                    return null;
                }
                int size = original.length + addition.length;
                if (size > MAX_FILE_BYTES) throw WorkspaceException.limit();
                if (MountTable.isOverlay(entry.mount)) decode(original);
                var combined = Arrays.copyOf(original, size);
                System.arraycopy(addition, 0, combined, original.length, addition.length);
                store.write(path, combined);
                return null;
            });
        }

        @Override
        public void mkdir(String path) {
            run(() -> {
                var entry = new Entry(path, true);
                backend(entry.mount).mkdir(entry.relative);
                return null;
            });
        }

        @Override
        public void rename(RenameParam param) {
            run(() -> {
                var source = new Entry(param.getSource(), true);
                var destination = new Entry(param.getDestination(), true);
                if (source.mount != destination.mount) throw WorkspaceException.denied();
                backend(source.mount).rename(source.file(), destination.file());
                return null;
            });
        }

        @Override
        public void delete(String path) {
            run(() -> {
                var entry = new Entry(path, true);
                backend(entry.mount).delete(entry.file());
                return null;
            });
        }

        private WorkspaceBackend backend(MountSpec mount) {
            if (mount.getPath().equals(TEMP.getPath())) {
                return temporary.computeIfAbsent(caller, ignored -> new MemoryFileSystem());
            }
            return backends.get(mount.getPath());
        }

        final class Entry {
            private final MountSpec mount;
            private final String relative;

            private Entry(String path, boolean write) {
                String name = VirtualPath.normalize(path);
                mount = mounts.resolve(caller, name, write);
                if (mount == null) throw WorkspaceException.denied();
                relative = relative(mount, name);
            }

            private String file() {
                if (relative.isEmpty()) throw WorkspaceException.invalid();
                return relative;
            }

            private DiskFileSystem privateDisk() {
                if (!mount.getGrants().isEmpty() || !caller.equals(WorkspaceCaller.module(mount.getOwner()))
                        || !(backend(mount) instanceof DiskFileSystem disk)) throw WorkspaceException.denied();
                return disk;
            }
        }
    }

    private final class ModuleFiles extends BoundFiles implements PrivateWorkspaceFiles {
        private ModuleFiles(WorkspaceCaller caller) {
            super(caller);
        }

        @Override
        public byte[] readRange(ReadRangeParam param) {
            return run(() -> {
                var entry = new Entry(param.getPath(), false);
                if (param.getOffset() == null || param.getCount() == null || param.getOffset() < 0
                        || param.getCount() < 0 || param.getCount() > MAX_FILE_BYTES) {
                    throw WorkspaceException.limit();
                }
                return entry.privateDisk().readRange(entry.file(), param.getOffset(), param.getCount());
            });
        }

        @Override
        public void append(WriteParam param) {
            run(() -> {
                var entry = new Entry(param.getPath(), true);
                entry.privateDisk().append(entry.file(), encode(param.getContent()));
                return null;
            });
        }

        @Override
        public void archive(RenameParam param) {
            run(() -> {
                var source = new Entry(param.getSource(), true);
                var destination = new Entry(param.getDestination(), true);
                if (!source.relative.isEmpty() || source.mount == destination.mount
                        || source.mount.getScope() != destination.mount.getScope() || destination.file().contains("/")) {
                    throw WorkspaceException.invalid();
                }
                source.privateDisk().archiveTo(destination.privateDisk(), destination.file());
                return null;
            });
        }
    }

    private static String relative(MountSpec mount, String name) {
        return name.equals(mount.getPath()) ? "" : name.substring(mount.getPath().length() + 1);
    }

    private static CharSequence decode(byte[] bytes) throws CharacterCodingException {
        return UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
    }

    private static byte[] encode(String text) {
        if (text == null) throw WorkspaceException.invalid();
        if (text.length() > WorkspaceFiles.MAX_FILE_BYTES) throw WorkspaceException.limit();
        byte[] bytes = text.getBytes(UTF_8);
        if (bytes.length > WorkspaceFiles.MAX_FILE_BYTES) throw WorkspaceException.limit();
        return bytes;
    }
}
