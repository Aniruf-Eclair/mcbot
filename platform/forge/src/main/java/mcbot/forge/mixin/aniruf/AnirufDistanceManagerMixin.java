package mcbot.forge.mixin.aniruf;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodiment;
import mcbot.forge.aniruf.embodiment.ForgeAnirufResidentChunks;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge 1.20.1 Mojmap and SRG selectors. Leave shared vanilla PLAYER tickets to other players. */
@Mixin(DistanceManager.class)
abstract class AnirufDistanceManagerMixin {
    @Unique private final ForgeAnirufResidentChunks mcbot$resident =
            new ForgeAnirufResidentChunks((DistanceManager) (Object) this);

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Inject(method = {"addPlayer", "m_140802_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void mcbot$addPlayer(
            @InfoParam({ParamTag.CATEGORY, ParamTag.POSITION}) SectionPos section,
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player, CallbackInfo callback) {
        if (mcbot$resident.addPlayer(section, ForgeAnirufEmbodiment.isCompanion(player))) callback.cancel();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Inject(method = {"removePlayer", "m_140828_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void mcbot$removePlayer(
            @InfoParam({ParamTag.CATEGORY, ParamTag.POSITION}) SectionPos section,
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player, CallbackInfo callback) {
        if (mcbot$resident.removePlayer(section, ForgeAnirufEmbodiment.isCompanion(player))) callback.cancel();
    }

    // Redirect only the lookups after vanilla has flushed pending natural spawn counter updates.
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Redirect(method = {"getNaturalSpawnChunkCount", "m_140816_"}, remap = false,
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ByteMap;size()I"))
    private int mcbot$spawnChunkCount(@InfoParam(ParamTag.AREA) Long2ByteMap chunks) {
        return mcbot$resident.spawnChunkCount(chunks);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Redirect(method = {"hasPlayersNearby", "m_140847_"}, remap = false,
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ByteMap;containsKey(J)Z"))
    private boolean mcbot$hasPlayersNearby(@InfoParam(ParamTag.AREA) Long2ByteMap chunks, long chunk) {
        return chunks.containsKey(chunk) || mcbot$resident.inSpawnRange(chunk);
    }
}
