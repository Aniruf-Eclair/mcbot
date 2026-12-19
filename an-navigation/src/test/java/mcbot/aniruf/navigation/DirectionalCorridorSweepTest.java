package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.clearance.ClearanceHazards.HAZARDS;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.BLOCK_CLEARANCE;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.HAZARD;
import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.aniruf.navigation.clearance.DirectionalCorridorSweep;
import mcbot.aniruf.navigation.clearance.LiveClearance;
import mcbot.aniruf.navigation.constant.ClearanceSamplingLimits;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.collision.domain.CollisionShapeResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

public class DirectionalCorridorSweepTest {
    private static final double HALF_WIDTH = 0.3;
    private static final double MARGIN = 0.12;
    private static final double FEET_Y = 64;

    @Test public void diagonalGrazeAllowsPathOutsideHalfWidthPlusMargin() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(5, 63, 3, 1);
            var from = new Vec3d(1, FEET_Y, 1);
            var to = new Vec3d(9, FEET_Y, 9);
            assertFalse(DirectionalCorridorSweep.touchesColumn(from, to, 5, 3, HALF_WIDTH + MARGIN));
            mcbot.platform.api.block.BlockRead blocks = ref -> snapshot(ref,
                    world.types.getOrDefault(ref.block(), "minecraft:stone"));
            assertFalse(DirectionalCorridorSweep.hazardsAlong("test", from, to, HALF_WIDTH, 1.8, blocks));
            world.types.put(new Coords(5, 63, 3), "minecraft:lava");
            assertTrue(axisAlignedWouldIncludeCorner(from, to, 5, 3, HALF_WIDTH));
            assertFalse(DirectionalCorridorSweep.hazardsAlong("test", from, to, HALF_WIDTH + MARGIN, 1.8, blocks));
        }
    }

    @Test public void corridorRejectsHazardInsideTheSweptVolume() {
        var from = new Vec3d(2, FEET_Y, 2);
        var to = new Vec3d(8, FEET_Y, 8);
        assertFalse(DirectionalCorridorSweep.hazardsAlong("test", from, to, HALF_WIDTH, 1.8, (ref) -> snapshot(ref, "stone")));
        assertTrue(DirectionalCorridorSweep.hazardsAlong("test", from, to, HALF_WIDTH, 1.8, (ref) -> {
            if (ref.block().x() == 4 && ref.block().z() == 4) return snapshot(ref, "minecraft:lava");
            return snapshot(ref, "stone");
        }));
    }

    @Test public void liveClearanceUsesDirectionalHazardsNotWholeSegmentBox() {
        var corridor = new CorridorFixture();
        var from = new Vec3d(1, FEET_Y, 1);
        var to = new Vec3d(9, FEET_Y, 9);
        corridor.hazard(5, 63, 3);
        var check = new LiveClearance(corridor.self, corridor, corridor, HALF_WIDTH + MARGIN, 1.8);
        assertNull(check.walk(from, to));
        corridor.types.put(new Coords(5, 63, 5), "minecraft:lava");
        assertTrue(DirectionalCorridorSweep.hazardsAlong("test", from, to, HALF_WIDTH + MARGIN, 1.8, corridor));
        var recheck = new LiveClearance(corridor.self, corridor, corridor, HALF_WIDTH + MARGIN, 1.8);
        assertEquals(HAZARD, recheck.walk(from, to));
    }

    @Test public void slabFeetScanStartsAtStandingFloorNotBlockBelowSlab() {
        var from = new Vec3d(1, 64.5, 1);
        var to = new Vec3d(2, 64.5, 1);
        BlockRead blocks = ref -> {
            if (ref.block().y() == 63) return snapshot(ref, "minecraft:lava");
            return snapshot(ref, "minecraft:stone");
        };
        assertFalse(DirectionalCorridorSweep.hazardsAlong("test", from, to, HALF_WIDTH, 1.8, blocks));
    }

    @Test public void liveClearanceRejectsMidSegmentWallWhenDestinationIsClear() {
        var corridor = new CorridorFixture();
        var from = new Vec3d(1, FEET_Y, 1);
        var to = new Vec3d(5, FEET_Y, 1);
        corridor.wall(3, (int) FEET_Y, 1);
        var check = new LiveClearance(corridor.self, corridor, corridor, HALF_WIDTH, 1.8);
        assertEquals(BLOCK_CLEARANCE, check.walk(from, to));
        assertNull(check.walk(from, new Vec3d(2, FEET_Y, 1)));
    }

    @Test public void boundedRadiusMatchesTerrainRowBudget() {
        assertEquals(16, ClearanceSamplingLimits.boundedRadius(16, 64.2, 1.8));
        assertTrue(ClearanceSamplingLimits.boundedRadius(64, 64, 1.8) < 64);
        assertTrue(HAZARDS.contains("minecraft:water"));
    }

    private static boolean axisAlignedWouldIncludeCorner(Vec3d from, Vec3d to, int x, int z, double halfWidth) {
        double minX = Math.min(from.x(), to.x()) - halfWidth;
        double maxX = Math.max(from.x(), to.x()) + halfWidth;
        double minZ = Math.min(from.z(), to.z()) - halfWidth;
        double maxZ = Math.max(from.z(), to.z()) + halfWidth;
        return x + 1 > minX && x < maxX && z + 1 > minZ && z < maxZ;
    }

    private static BlockSnapshot snapshot(BlockRef ref, String type) {
        boolean air = "air".equals(type);
        return new BlockSnapshot(ref, air, type, TerrainStatus.LOADED, null);
    }

    private static final class CorridorFixture implements mcbot.platform.api.block.BlockRead,
            mcbot.platform.api.world.collision.WorldCollisionRead {
        final mcbot.platform.api.aniruf.AnirufRef self =
                new mcbot.platform.api.aniruf.AnirufRef(new mcbot.platform.api.entity.EntityRef(
                        java.util.UUID.randomUUID(), "test"));
        final Map<Coords, String> types = new HashMap<>();

        void hazard(int x, int y, int z) {
            types.put(new Coords(x, y, z), "minecraft:lava");
        }

        void wall(int x, int y, int z) {
            walls.add(new Box3d(x, y, z, x + 1, y + 2, z + 1));
        }

        final java.util.List<Box3d> walls = new java.util.ArrayList<>();

        @Override public BlockSnapshot read(BlockRef ref) {
            String type = types.getOrDefault(ref.block(), "minecraft:stone");
            return snapshot(ref, type);
        }

        @Override public CollisionQueryResult query(CollisionQueryParam param) {
            var box = param.getBox();
            double supportY = Math.floor(box.minY()) - 1;
            var support = new Box3d(box.minX(), supportY, box.minZ(), box.maxX(), supportY + 1, box.maxZ());
            boolean block = false;
            for (var wall : walls) {
                if (wall.maxX() > box.minX() && wall.minX() < box.maxX()
                        && wall.maxY() > box.minY() && wall.minY() < box.maxY()
                        && wall.maxZ() > box.minZ() && wall.minZ() < box.maxZ()) {
                    block = true;
                    break;
                }
            }
            return new CollisionQueryResult(TerrainStatus.LOADED, block, false, List.of(support));
        }

        @Override public CollisionShapeResult shape(CollisionShapeParam param) {
            throw new AssertionError("unused");
        }
    }
}