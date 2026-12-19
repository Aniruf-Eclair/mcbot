package mcbot.forge.storage;

import java.nio.file.Path;
import mcbot.platform.storage.WorldStorage;
import mcbot.platform.storage.constant.StorageLayout;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

final class ForgeWorldStorage implements WorldStorage {
    private final MinecraftServer server;

    ForgeWorldStorage(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public Path worldDirectory() {
        return server.getWorldPath(LevelResource.ROOT);
    }

    @Override
    public Path serverConfigDirectory() {
        return server.getWorldPath(new LevelResource(StorageLayout.SERVER_CONFIG_SEGMENT));
    }
}