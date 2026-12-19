package mcbot.platform.storage;

import java.nio.file.Path;
import mcbot.platform.storage.constant.StorageLayout;

/** Paths under the MC <em>instance</em> (game / run directory), not a specific world save. */
public interface InstanceStorage {

    Path gameDirectory();

    /** Only this subtree is available for registered instance workspace directories. */
    default Path workspaceDirectory() {
        return gameDirectory().resolve(StorageLayout.WORKSPACE_SEGMENT);
    }

    default Path mcpMarkerFile() {
        return gameDirectory().resolve(StorageLayout.MCP_MARKER_FILE);
    }

    default Path logDirectory() {
        return gameDirectory().resolve(StorageLayout.LOG_DIRECTORY_RELATIVE);
    }

    default Path jsonTableDirectory() {
        return gameDirectory().resolve(StorageLayout.JSON_TABLE_DATA_SEGMENT);
    }
}
