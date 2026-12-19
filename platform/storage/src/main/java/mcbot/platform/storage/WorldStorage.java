package mcbot.platform.storage;

import java.nio.file.Path;
import mcbot.platform.storage.constant.StorageLayout;

/** Paths under the active world / level save on the logical server. */
public interface WorldStorage {

    Path worldDirectory();

    default Path agentWorkspaceDirectory() {
        return worldDirectory().resolve(StorageLayout.AGENT_WORKSPACE_SEGMENT);
    }

    default Path serverConfigFile() {
        return serverConfigDirectory().resolve(StorageLayout.SERVER_CONFIG_FILE);
    }

    /** Directory matching MC {@code LevelResource} {@link StorageLayout#SERVER_CONFIG_SEGMENT}. */
    default Path serverConfigDirectory() {
        return worldDirectory().resolve(StorageLayout.SERVER_CONFIG_SEGMENT);
    }
}