package mcbot.forge.aniruf.embodiment;

import java.nio.file.Files;
import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Vanilla playerdata presence for the embodied companion profile. */
final class ForgeAnirufEmbodimentPlayerData {
    private ForgeAnirufEmbodimentPlayerData() {}

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    static boolean hasSavedPlayer(MinecraftServer server, @InfoParam(ParamTag.IDENTITY) UUID profileUuid) {
        var path = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(profileUuid + ".dat");
        return Files.isRegularFile(path);
    }
}