package mcbot.forge.mixin.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.world.terrain.ForgeWorldTerrainRead;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe the common write path, including fluids, pistons and edits without client updates. */
@Mixin(LevelChunk.class)
abstract class LevelChunkTerrainMixin {
    @InfoMethod({MethodTag.TERRAIN, MethodTag.EVENT})
    @Inject(method = {"setBlockState", "m_6978_"}, at = @At("HEAD"), remap = false)
    private void mcbot$changing(@InfoParam(ParamTag.POSITION) BlockPos pos,
            @InfoParam(ParamTag.TYPE) BlockState state, @InfoParam(ParamTag.STATUS) boolean moving,
            CallbackInfoReturnable<BlockState> callback) {
        var chunk = (LevelChunk) (Object) this;
        ForgeWorldTerrainRead.changed(chunk.getLevel(), pos.getX(), pos.getZ(), 1);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.EVENT})
    @Inject(method = {"setLoaded", "m_62913_"}, at = @At("HEAD"), remap = false)
    private void mcbot$transition(@InfoParam(ParamTag.STATUS) boolean loaded, CallbackInfo callback) {
        var chunk = (LevelChunk) (Object) this;
        var pos = chunk.getPos();
        ForgeWorldTerrainRead.changed(chunk.getLevel(), pos.getMinBlockX(), pos.getMinBlockZ(), 16);
    }
}
