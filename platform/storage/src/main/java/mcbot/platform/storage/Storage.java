package mcbot.platform.storage;

/** Static facade for loader-resolved paths after {@link #install}. */
public final class Storage {
    private static volatile Binding binding;

    private Storage() {}

    public static void install(StorageRoots storageRoots) {
        binding = storageRoots == null ? null : new Binding(storageRoots);
    }

    public static void clear() {
        binding = null;
    }

    public static InstanceStorage instance() {
        return require().instance();
    }

    public static WorldStorage world() {
        return require().world();
    }

    public static StorageRoots require() {
        return binding().roots();
    }

    public static Binding binding() {
        Binding active = binding;
        if (active == null) {
            throw new IllegalStateException("Storage is not installed");
        }
        return active;
    }

    /** A new installation invalidates existing consumers even when the same save is reopened. */
    public static final class Binding {
        private final StorageRoots roots;

        private Binding(StorageRoots roots) {
            this.roots = roots;
        }

        public StorageRoots roots() { return roots; }

        public boolean isCurrent() { return this == binding; }
    }
}
