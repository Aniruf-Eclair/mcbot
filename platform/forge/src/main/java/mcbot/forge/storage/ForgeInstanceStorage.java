package mcbot.forge.storage;

import java.nio.file.Path;
import mcbot.platform.storage.InstanceStorage;

final class ForgeInstanceStorage implements InstanceStorage {
    private final Path gameDirectory;

    ForgeInstanceStorage(Path gameDirectory) {
        this.gameDirectory = gameDirectory;
    }

    @Override
    public Path gameDirectory() {
        return gameDirectory;
    }
}