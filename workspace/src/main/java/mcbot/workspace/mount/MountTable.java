package mcbot.workspace.mount;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.enums.WorkspaceAccess;
import mcbot.workspace.enums.WorkspaceDirectory;
import mcbot.workspace.enums.WorkspaceScope;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.VirtualPath;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;

/** Built once from trusted registrations. Ownership, additional grants and paths are frozen together. */
public final class MountTable {
    public static final String WORLD_PREFIX = "/world";
    public static final String INSTANCE_PREFIX = "/instance";

    private final List<MountSpec> mounts = new ArrayList<>();
    private final List<MountSpec> routes = new ArrayList<>();

    public MountTable(boolean includeInstance, WorkspaceOptions options) {
        for (var mount : WorkspaceDirectory.values()) {
            var grants = new HashMap<>(mount.getGrants());
            if (options.getGrants().containsKey(mount)) {
                switch (mount) {
                    case LUA_SCRIPTS, LUA_MODULES, SHARED -> grants.putAll(options.getGrants().get(mount));
                    default -> throw WorkspaceException.denied();
                }
            }
            register(new MountSpec(mount.getPath(), mount.getScope(), mount.getDirectory(), mount.getOwner(), grants));
        }
        for (var mount : options.getMounts()) register(mount);
        if (!includeInstance) mounts.removeIf(mount -> mount.getScope() == WorkspaceScope.INSTANCE);
        for (var mount : mounts) {
            routes.add(mount);
            if (mount.getScope() == WorkspaceScope.OVERLAY) {
                routes.add(alias(mount, WORLD_PREFIX, WorkspaceScope.WORLD));
                if (includeInstance) routes.add(alias(mount, INSTANCE_PREFIX, WorkspaceScope.INSTANCE));
            }
        }
    }

    private static MountSpec alias(MountSpec mount, String prefix, WorkspaceScope scope) {
        return new MountSpec(VirtualPath.normalize(prefix + mount.getPath()), scope,
                mount.getDirectory(), mount.getOwner(), mount.getGrants());
    }

    private void register(MountSpec spec) {
        String path = VirtualPath.normalize(spec.getPath());
        String directory = VirtualPath.relative(spec.getDirectory());
        if (path.equals("/") || spec.getScope() == null || directory.isEmpty() || directory.contains("~")
                || directory.codePoints().anyMatch(c -> Character.getType(c) == Character.FORMAT)) {
            throw WorkspaceException.invalid();
        }
        WorkspaceCaller.module(spec.getOwner());
        if (overlap(path, WORLD_PREFIX) || overlap(path, INSTANCE_PREFIX)) {
            throw new WorkspaceException("conflict", "Reserved workspace layer path");
        }
        for (var previous : mounts) {
            if (overlap(path, previous.getPath()) || shareRoot(spec.getScope(), previous.getScope())
                    && overlap(directory, previous.getDirectory())) {
                throw new WorkspaceException("conflict", "Overlapping workspace registrations");
            }
        }
        mounts.add(new MountSpec(path, spec.getScope(), directory, spec.getOwner(), Map.copyOf(spec.getGrants())));
    }

    private static boolean shareRoot(WorkspaceScope first, WorkspaceScope second) {
        if (first == second) return true;
        if (first == WorkspaceScope.MEMORY || second == WorkspaceScope.MEMORY) return false;
        return first == WorkspaceScope.OVERLAY || second == WorkspaceScope.OVERLAY;
    }

    private static boolean overlap(String first, String second) {
        String a = key(first) + "/";
        String b = key(second) + "/";
        return a.startsWith(b) || b.startsWith(a);
    }

    private static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }

    public List<MountSpec> entries() {
        return List.copyOf(mounts);
    }

    /** Includes explicit aliases, whose route scope is their physical source. */
    public static boolean isOverlay(MountSpec mount) {
        return mount.getScope() == WorkspaceScope.OVERLAY || mount.getPath().startsWith(WORLD_PREFIX + "/")
                || mount.getPath().startsWith(INSTANCE_PREFIX + "/");
    }

    public MountSpec resolve(WorkspaceCaller caller, String path, boolean write) {
        for (var mount : routes) {
            if (!mount.getPath().equals(path) && !path.startsWith(mount.getPath() + "/")) continue;
            var grant = access(mount, caller);
            if (grant == null || write && grant != WorkspaceAccess.READ_WRITE) throw WorkspaceException.denied();
            return mount;
        }
        if (write) throw WorkspaceException.denied();
        return null;
    }

    /** Virtual parents exist only if at least one descendant is visible. */
    public List<String> children(WorkspaceCaller caller, String path) {
        var names = new TreeSet<String>();
        String prefix = path.equals("/") ? "/" : path + "/";
        for (var mount : routes) {
            String child = mount.getPath();
            if (child.startsWith(prefix) && access(mount, caller) != null) {
                int split = child.indexOf('/', prefix.length());
                names.add(split < 0 ? child : child.substring(0, split));
            }
        }
        if (names.isEmpty() && !path.equals("/")) throw WorkspaceException.denied();
        return List.copyOf(names);
    }

    private static WorkspaceAccess access(MountSpec mount, WorkspaceCaller caller) {
        if (mount.getPath().equals(WorkspaceDirectory.TEMP.getPath())) return WorkspaceAccess.READ_WRITE;
        return WorkspaceCaller.module(mount.getOwner()).equals(caller)
                ? WorkspaceAccess.READ_WRITE : mount.getGrants().get(caller);
    }
}
