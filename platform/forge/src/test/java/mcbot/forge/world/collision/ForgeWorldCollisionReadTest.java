package mcbot.forge.world.collision;

import static mcbot.platform.api.world.terrain.enums.TerrainStatus.*;
import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.common.spatial.Box3d;
import mcbot.forge.world.terrain.TerrainFixture;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.terrain.TerrainVolumes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.junit.Test;

public class ForgeWorldCollisionReadTest extends TerrainFixture {
    private static CollisionQueryResult probe(Map<BlockPos, BlockState> states, Box3d box, double depth) {
        var param = new CollisionQueryParam("test:level", box);
        param.setSupportDepth(depth);
        return ForgeWorldCollisionRead.blocks(chunk(states), param, CollisionContext.empty());
    }

    @Test
    public void collisionCostMatchesTheActualScanIncludingTheSupportRowAndHalo() {
        var reads = new AtomicInteger();
        var states = new HashMap<BlockPos, BlockState>() {
            @Override public BlockState getOrDefault(Object pos, BlockState fallback) {
                reads.incrementAndGet();
                return fallback;
            }
        };
        var box = new Box3d(3.2, 64, 3.2, 3.8, 65.8, 3.8);
        for (double depth : new double[] {0, 0.5, 63.999, 64, 64.001}) {
            reads.set(0);
            assertEquals(LOADED, probe(states, box, depth).getStatus());
            assertEquals(reads.get(), TerrainVolumes.collisionScanCells(box, depth));
        }
        assertEquals(621, TerrainVolumes.collisionScanCells(box, 64d));
    }

    @Test
    public void shapesKeepNativeWorldPrecisionAndDistinguishAirFromUnloaded() {
        var pos = new BlockPos(3, 1, 3);
        var terrain = chunk(Map.of(pos, Blocks.WHITE_CARPET.defaultBlockState()));
        var context = CollisionContext.empty();
        var carpet = ForgeWorldCollisionRead.shape(terrain, pos, context);
        assertEquals(new Box3d(3, 1, 3, 4, 1.0625, 4), carpet.getBoxes().get(0));
        assertTrue(ForgeWorldCollisionRead.shape(terrain, pos.above(), context).getBoxes().isEmpty());
        var unknown = ForgeWorldCollisionRead.shape(terrain, pos.west(4), context);
        assertEquals(UNLOADED, unknown.getStatus());
        assertNull(unknown.getBoxes());
    }

    @Test
    public void onlyStableGeometryCanCrossSamplingWindows() {
        var pos = new BlockPos(3, 63, 3);
        var context = CollisionContext.empty();
        for (var block : new net.minecraft.world.level.block.Block[] {
                Blocks.STONE, Blocks.AIR, Blocks.STONE_SLAB, Blocks.GRASS_BLOCK}) {
            assertTrue(ForgeWorldCollisionRead.shape(chunk(Map.of(pos, block.defaultBlockState())), pos, context)
                    .isStable());
        }
        for (var block : new net.minecraft.world.level.block.Block[] {
                Blocks.POWDER_SNOW, Blocks.WATER, Blocks.SCAFFOLDING, Blocks.CHEST}) {
            assertFalse(ForgeWorldCollisionRead.shape(chunk(Map.of(pos, block.defaultBlockState())), pos, context)
                    .isStable());
        }
    }

    @Test
    public void slabTopSupportsButDoesNotIntersectFeet() {
        var states = Map.of(new BlockPos(3, 1, 3), Blocks.STONE_SLAB.defaultBlockState());
        var standing = probe(states, new Box3d(3.2, 1.5, 3.3, 3.8, 3.1, 3.7), 0);
        assertEquals(LOADED, standing.getStatus());
        assertFalse(standing.getBlockCollision());
        assertEquals(new Box3d(3, 1, 3, 4, 1.5, 4), standing.getSupports().get(0));
        assertTrue(probe(states, new Box3d(3.2, 1.499, 3.3, 3.8, 3.1, 3.7), 0).getBlockCollision());
        var edge = probe(states, new Box3d(4, 1.5, 3, 5, 3, 4), 1);
        assertTrue(edge.getSupports().isEmpty());
    }

    @Test
    public void stairSectionsPreserveBothHeightsAndTheHighestOverlappingSurfaceWins() {
        var states = Map.of(new BlockPos(3, 1, 3), Blocks.STONE_STAIRS.defaultBlockState());
        var upper = probe(states, new Box3d(3, 2, 3, 4, 3, 4), 1);
        assertFalse(upper.getBlockCollision());
        assertEquals(2.0, upper.getSupports().get(0).maxY(), 0);
        var lower = probe(states, new Box3d(3, 2, 3.6, 4, 3, 4), 0.5);
        assertEquals(1.5, lower.getSupports().get(0).maxY(), 0);
        assertTrue(probe(states, new Box3d(3, 2, 3.6, 4, 3, 4), 0.499).getSupports().isEmpty());
    }

    @Test
    public void detectsFenceAboveItsOwnCellAndRejectsPartialResults() {
        var states = Map.of(new BlockPos(3, 1, 3), Blocks.OAK_FENCE.defaultBlockState());
        var above = probe(states, new Box3d(3.4, 2.1, 3.4, 3.6, 3, 3.6), 0);
        assertTrue(above.getBlockCollision());
        var unloaded = probe(states, new Box3d(15, 2, 3, 16, 3, 4), 1);
        assertEquals(UNLOADED, unloaded.getStatus());
        assertNull(unloaded.getBlockCollision());
        assertNull(unloaded.getSupports());
        assertEquals(OUT_OF_BOUNDS, probe(states, new Box3d(3, -64, 3, 4, -63, 4), 1).getStatus());
    }
}
