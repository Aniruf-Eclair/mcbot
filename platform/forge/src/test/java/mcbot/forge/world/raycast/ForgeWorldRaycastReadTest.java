package mcbot.forge.world.raycast;

import static org.junit.Assert.*;

import java.util.Map;
import mcbot.common.domain.VecCoords;
import mcbot.forge.world.terrain.TerrainFixture;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.Test;

public class ForgeWorldRaycastReadTest extends TerrainFixture {
    private static ClipContext ray(double x, double y, double start, double end) {
        return new ClipContext(new Vec3(x, y, start), new Vec3(x, y, end),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null);
    }

    private static RaycastResult cast(Map<BlockPos, BlockState> states, ClipContext context) {
        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        var param = new RaycastParam("minecraft:overworld", new VecCoords(from.x, from.y, from.z),
                new VecCoords(to.x, to.y, to.z), null, from.distanceTo(to), true, false, false);
        return ForgeWorldRaycastRead.clipBlocks(chunk(states), param, context);
    }

    @Test
    public void firstHitReportsOnlyTheSampledBlockStateCapability() {
        var pos = new BlockPos(0, 0, 2);
        var path = ray(.5, .5, .5, 5);
        var nest = Blocks.BEE_NEST.defaultBlockState();
        assertEquals(Boolean.TRUE, cast(Map.of(pos, nest), path).hasBlockEntity());
        assertEquals(Boolean.FALSE, cast(Map.of(pos, Blocks.STONE.defaultBlockState(),
                pos.south(), nest), path).hasBlockEntity());
        assertNull(cast(Map.of(), path).hasBlockEntity());

        var fluid = new ClipContext(path.getFrom(), path.getTo(), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, null);
        var param = new RaycastParam("minecraft:overworld", new VecCoords(.5, .5, .5),
                new VecCoords(.5, .5, 5), null, 4.5, true, false, true);
        var water = Blocks.WATER.defaultBlockState();
        water.initCache(); // TerrainFixture skips Forge's final block-state cache pass.
        var result = ForgeWorldRaycastRead.clipBlocks(chunk(Map.of(pos, water)), param, fluid);
        assertEquals(RaycastHitKind.FLUID, result.kind());
        assertNull(result.hasBlockEntity());
    }

    @Test
    public void waterloggedSlabOnlyObscuresItsOutlineWhenFluidsAreOff() {
        var slab = Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        var blocks = Map.of(new BlockPos(0, 0, 2), slab);
        var hit = cast(blocks, ray(.123, .25, .5, 4));
        assertEquals(RaycastHitKind.BLOCK, hit.kind());
        assertEquals(InteractBlockFace.NORTH, hit.face().orElseThrow());
        assertEquals(.123, hit.hitPos().x(), 1e-10);
        assertEquals(RaycastHitKind.MISS, cast(blocks, ray(.123, .75, .5, 4)).kind());
    }

    @Test
    public void unloadedChunkStopsRayAtTheBoundaryUnlessBlockedEarlier() {
        var context = ray(.123, .25, 14.375, 18);
        var hit = cast(Map.of(), context);
        assertEquals(RaycastHitKind.UNLOADED, hit.kind());
        assertNull(hit.hasBlockEntity());
        assertEquals(new VecCoords(.123, .25, 16), hit.hitPos());
        assertEquals(1.625, hit.distance(), 1e-10);
        assertTrue(hit.block().isEmpty());
        assertTrue(hit.face().isEmpty());
        var wall = Map.of(new BlockPos(0, 0, 15), Blocks.STONE.defaultBlockState());
        assertEquals(RaycastHitKind.BLOCK, cast(wall, context).kind());
    }

    @Test
    public void unknownCellAtSegmentEndpointsKeepsTheCorrectDistance() {
        var atEnd = cast(Map.of(), ray(.125, .25, 13.625, 16));
        assertEquals(RaycastHitKind.UNLOADED, atEnd.kind());
        assertEquals(2.375, atEnd.distance(), 1e-10);
        var atStart = cast(Map.of(), ray(.125, .25, 16.25, 14));
        assertEquals(RaycastHitKind.UNLOADED, atStart.kind());
        assertEquals(0, atStart.distance(), 1e-10);
    }

    @Test
    public void unknownNeighborInvalidatesBothHitsAndMissesWithinLoadedChunk() {
        var cell = new BlockPos(15, 0, 3);
        // Simulate a dynamic outline consulting a neighbor outside the ray's loaded chunk.
        var context = new ClipContext(new Vec3(15.25, .5, 1.75), new Vec3(15.25, .5, 6),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null) {
            @Override
            public VoxelShape getBlockShape(BlockState state, BlockGetter world, BlockPos pos) {
                if (pos.equals(cell)) world.getBlockState(pos.east());
                return super.getBlockShape(state, world, pos);
            }
        };
        for (var block : new BlockState[] {Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState()}) {
            var hit = cast(Map.of(cell, block), context);
            assertEquals(RaycastHitKind.UNLOADED, hit.kind());
            assertEquals(new VecCoords(15.25, .5, 3), hit.hitPos());
            assertEquals(1.25, hit.distance(), 1e-10);
            assertTrue(hit.block().isEmpty());
        }
    }
}
