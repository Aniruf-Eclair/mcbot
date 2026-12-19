package mcbot.forge.block;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.function.ToIntBiFunction;
import java.util.stream.Stream;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockDetailView;
import mcbot.platform.api.block.domain.BlockFluidView;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class ForgeBlockRead implements BlockRead {
    private final Supplier<MinecraftServer> server;

    public ForgeBlockRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    @Override
    public BlockSnapshot read(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        return query(ref, false);
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    @Override
    public BlockSnapshot inspect(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        return query(ref, true);
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    private BlockSnapshot query(@InfoParam(ParamTag.REFERENCE) BlockRef ref, boolean detailed) {
        ServerLevel level = ForgeLoadedTerrain.level(server, ref.dimensionKey());
        return sample(ref, level == null ? null : ForgeLoadedTerrain.of(level),
                detailed && level != null ? level::getBrightness : null);
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    static BlockSnapshot sample(
            @InfoParam(ParamTag.REFERENCE) BlockRef ref, ForgeLoadedTerrain terrain,
            @InfoParam(ParamTag.POSITION) ToIntBiFunction<LightLayer, BlockPos> light) {
        var coords = ref.block();
        var pos = new BlockPos(coords.x(), coords.y(), coords.z());
        var status = terrain == null ? TerrainStatus.UNKNOWN_DIMENSION : terrain.status(pos);
        if (status != TerrainStatus.LOADED) return new BlockSnapshot(ref, null, null, status, null);

        BlockState state = terrain.getBlockState(pos);
        String key = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (light == null) return new BlockSnapshot(ref, state.isAir(), key);

        float hardness = state.getDestroySpeed(terrain, pos);
        if (terrain.incomplete()) return new BlockSnapshot(ref, null, null, TerrainStatus.UNLOADED, null);
        Map<String, String> values = new TreeMap<>();
        for (Property<?> property : state.getProperties()) {
            values.put(property.getName(), serializedValue(state, property));
        }
        var fluid = state.getFluidState();
        var fluidView = fluid.isEmpty() ? null : new BlockFluidView(
                BuiltInRegistries.FLUID.getKey(fluid.getType()).toString(), fluid.getAmount(), fluid.isSource());
        var details = new BlockDetailView(Collections.unmodifiableMap(values), tags(state.getTags()), fluidView, hardness,
                light.applyAsInt(LightLayer.SKY, pos), light.applyAsInt(LightLayer.BLOCK, pos));
        return new BlockSnapshot(ref, state.isAir(), key, status, details);
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    private static <T extends Comparable<T>> String serializedValue(
            @InfoParam(ParamTag.STATUS) BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    static List<String> tags(Stream<TagKey<Block>> tags) {
        return tags.map(tag -> tag.location().toString()).sorted().toList();
    }
}
