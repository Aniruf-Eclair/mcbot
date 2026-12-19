package mcbot.forge.world.terrain;

import java.util.Map;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.registries.GameData;
import org.junit.BeforeClass;

/** A loaded chunk at (0,0), with the surrounding chunks absent. */
public abstract class TerrainFixture {
    @BeforeClass
    public static void registries() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        var ready = Bootstrap.class.getDeclaredField("isBootstrapped");
        ready.setAccessible(true);
        if (!ready.getBoolean(null)) {
            ready.setBoolean(null, true);
            BuiltInRegistries.bootStrap();
            GameData.vanillaSnapshot();
        }
    }

    protected static ForgeLoadedTerrain chunk(Map<BlockPos, BlockState> states) {
        BlockGetter chunk = new BlockGetter() {
            @Override public int getHeight() { return 384; }
            @Override public int getMinBuildHeight() { return -64; }
            @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
            @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                return states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            }
        };
        var bounds = new WorldBounds(-64, 320, -32.0, -32.0, 32.0, 32.0);
        return new ForgeLoadedTerrain(bounds, (x, z) -> x == 0 && z == 0 ? chunk : null);
    }
}
