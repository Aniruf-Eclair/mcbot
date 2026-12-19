package mcbot.forge.storage;

import mcbot.platform.storage.StorageRoots;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;

public final class ForgeStorageRoots {
    private ForgeStorageRoots() {}

    public static StorageRoots forServer(MinecraftServer server) {
        return new StorageRoots(
                new ForgeInstanceStorage(FMLPaths.GAMEDIR.get()),
                new ForgeWorldStorage(server));
    }
}