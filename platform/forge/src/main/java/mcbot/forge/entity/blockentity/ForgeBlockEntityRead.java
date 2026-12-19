package mcbot.forge.entity.blockentity;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.entity.blockentity.BlockEntityRead;
import mcbot.platform.api.entity.blockentity.BlockEntityRef;
import mcbot.platform.api.entity.blockentity.BlockEntitySnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class ForgeBlockEntityRead implements BlockEntityRead {
    private final Supplier<MinecraftServer> server;

    public ForgeBlockEntityRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY, MethodTag.OBSERVATION})
    @Override
    public BlockEntitySnapshot read(@InfoParam(ParamTag.REFERENCE) BlockEntityRef ref) {
        ServerLevel level = ForgeEntityRefs.level(server.get(), ref.dimensionKey());
        if (level == null) {
            return absent(ref);
        }
        var block = ref.block();
        BlockEntity blockEntity = level.getBlockEntity(new BlockPos(block.x(), block.y(), block.z()));
        if (blockEntity == null) {
            return absent(ref);
        }
        String typeKey = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()).toString();
        return new BlockEntitySnapshot(ref, typeKey, true);
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static BlockEntitySnapshot absent(@InfoParam(ParamTag.REFERENCE) BlockEntityRef ref) {
        return new BlockEntitySnapshot(ref, "", false);
    }
}