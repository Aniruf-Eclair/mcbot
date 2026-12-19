package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;
import static org.junit.Assert.*;

import java.util.List;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.clearance.GroundSupport;
import mcbot.aniruf.navigation.surface.SurfaceGrid;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import org.junit.Test;

public class GeometryTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);

    @Test public void capturesUnroundedOriginAndProbesAllLoadedCellsIncludingHalo() throws Exception {
        try (var world = new TestTerrain()) {
            world.body = new Box3d(.08, 64, .27, .68, 65.8, .87);
            world.unloaded.add(new Coords(-4, 64, 0));
            world.unknownShapes.add(new Coords(4, 64, 0));
            var map = world.snapshot();
            var sample = map.getSampling();
            assertEquals(.38, sample.getStart().x(), 1.e-12);
            assertEquals(.57, sample.getStart().z(), 1.e-12);
            assertEquals(1L, sample.getFirstTick().longValue());
            assertEquals(7L, sample.getLastTick().longValue());
            assertEquals(java.util.Map.of(1L, 12, 2L, 12, 3L, 12, 4L, 12, 5L, 12, 6L, 12, 7L, 9), world.columnsPerTick);
            assertEquals(891, world.cells);
            assertEquals(890, world.shapes);
            assertEquals(2, sample.getUnknownCells().intValue());
            assertEquals(UNKNOWN, new Clearance(map).stand(new Vec3d(3.5, 64, .5)));
            assertEquals(UNKNOWN, new Clearance(map).stand(new Vec3d(-2.5, 64, .5)));
        }
    }

    @Test public void findsSlabsStairsCarpetAndOverlappingFloorsAtExactHeights() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, .5);
            world.blocks.put(new Coords(2, 64, 0), List.of(new Box3d(2, 64, 0, 3, 64.5, 1),
                    new Box3d(2.5, 64.5, 0, 3, 65, 1)));
            world.block(0, 64, 1, 1. / 16);
            world.blocks.put(new Coords(-1, 65, 0), List.of(new Box3d(-1, 65.875, 0, 0, 66, 1)));
            var map = world.snapshot();
            var grid = new SurfaceGrid(map, List.of());
            var slab = new Vec3d(1.5, 64.5, .5);
            var stairs = new Vec3d(2.5, 65, .5);
            assertTrue(grid.find(slab) >= 0);
            assertTrue(grid.find(stairs) >= 0);
            assertEquals(-1, grid.find(new Vec3d(2.5, 64.5, .5)));
            assertTrue(grid.find(new Vec3d(.5, 64.0625, 1.5)) >= 0);
            assertTrue(grid.find(new Vec3d(-.5, 64, .5)) >= 0);
            assertTrue(grid.find(new Vec3d(-.5, 66, .5)) >= 0);
            var movement = new Traversal(map);
            assertEquals(STEP_UP, movement.between(START, slab));
            assertEquals(STEP_UP, movement.between(slab, stairs));
            assertEquals(STEP_DOWN, movement.between(stairs, slab));
        }
    }

    @Test public void respectsJumpDropFenceAndHeadroom() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, 1);
            world.block(-1, 64, 0, 1.5);
            world.block(0, 63, 1, 0);
            world.block(0, 61, 1, 1);
            var high = new Vec3d(1.5, 65, .5);
            var movement = new Traversal(world.snapshot());
            assertEquals(JUMP, movement.between(START, high));
            assertEquals(DROP, movement.between(START, new Vec3d(.5, 62, 1.5)));
            assertNull(movement.between(START, new Vec3d(.5, 61.99, 1.5)));
            assertNull(movement.between(START, new Vec3d(-.5, 65.5, .5)));
            assertTrue(movement.blocked().containsAll(List.of(TOO_FAR_DOWN, TOO_HIGH)));
            world.block(0, 66, 0, 1);
            var cramped = new Traversal(world.snapshot());
            assertNull(cramped.between(START, high));
            assertTrue(cramped.blocked().contains(HEADROOM));
            world.block(0, 65, 0, 1);
            assertEquals(BLOCK_CLEARANCE, new Clearance(world.snapshot()).stand(START));
        }
    }

    @Test public void diagonalSweepAndDirectWalkRejectCornersThinWallsGapsAndLava() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, 1);
            world.block(0, 64, 1, 1);
            var across = new Vec3d(2.5, 64, .5);
            var diagonal = new Vec3d(1.5, 64, 1.5);
            assertNull(new Traversal(world.snapshot()).between(START, diagonal));
            world.blocks.put(new Coords(1, 64, 0), List.of(new Box3d(1.023, 64, 0, 1.024, 65, 1)));
            assertEquals(BLOCK_CLEARANCE, new Clearance(world.snapshot()).walk(START, across));
            world.block(1, 64, 0, 0);
            world.block(1, 63, 0, 0);
            assertEquals(UNSUPPORTED, new Clearance(world.snapshot()).walk(START, across));
            world.block(1, 63, 0, 1);
            world.types.put(new Coords(1, 64, 0), "minecraft:lava");
            assertEquals(HAZARD, new Clearance(world.snapshot()).walk(START, across));
        }
    }

    @Test public void walkingNeedsContinuousCentreSupportAcrossOffsetBanksAndBlockSeams() throws Exception {
        try (var world = new TestTerrain()) {
            world.body = new Box3d(25.2, 110, 6.2, 25.8, 111.8, 6.8);
            for (int x = 25; x <= 28; x++) {
                world.block(x, x < 27 ? 109 : 108, 6, 1);
                world.block(x, x < 28 ? 109 : 108, 7, 1);
            }
            var map = world.snapshot();
            var from = map.getSampling().getStart();
            var check = new Clearance(map);
            assertEquals(UNSUPPORTED, check.walk(from, new Vec3d(28, 110, 7)));
            // Both centres are over the upper bank but the connecting line crosses the lower notch.
            assertEquals(UNSUPPORTED, check.walk(from, new Vec3d(27.8, 110, 7.1)));
            assertNull(check.walk(from, new Vec3d(26, 110, 7)));
            assertNull(check.walk(new Vec3d(27.5, 109, 6.5), new Vec3d(28.5, 109, 6.5)));
            assertEquals(DROP, new Traversal(map).between(new Vec3d(26.5, 110, 6.5),
                    new Vec3d(27.5, 109, 6.5)));
        }
    }

    @Test public void crossesNegativeIntegerSeamsAlongASingleBlockPath() throws Exception {
        try (var world = new TestTerrain()) {
            for (int x = -3; x <= 2; x++) {
                world.block(x, 63, -1, 0);
                world.block(x, 63, 1, 0);
            }
            var check = new Clearance(world.snapshot());
            assertNull(check.walk(new Vec3d(-2, 64, 0), new Vec3d(2, 64, 0)));
            assertNull(check.walk(new Vec3d(2, 64, .5), new Vec3d(-2, 64, .5)));
            assertEquals(UNSUPPORTED, check.walk(START, new Vec3d(-2, 64, -.05)));
        }
    }

    @Test public void recoveryAndLiveChecksAgreeOnTheSideOfANegativeDiagonal() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(-3, 63, 0, 0);
            var map = world.snapshot();
            var retry = new TerrainSnapshot(new NavigationBounds(3, 2, 2, 128, true), map.getSampling(),
                    map.getBody(), map.getBorder(), map.getMin(), map.getSide(), map.getColumns());
            var faces = map.getColumns().stream().flatMap(c -> c.getSolids().stream()).toList();
            var from = new Vec3d(-1.5, 64, .6);
            var to = new Vec3d(-2.5, 64, 1.6);
            var across = new Vec3d(-2.5, 64, 1.39);
            for (var check : List.of(new Clearance(map), new Clearance(retry))) {
                assertNull(check.walk(from, to));
                assertNull(check.walk(to, from));
                assertEquals(UNSUPPORTED, check.walk(from, across));
                assertEquals(UNSUPPORTED, check.walk(across, from));
            }
            assertTrue(GroundSupport.covers(faces, from, to));
            assertTrue(GroundSupport.covers(faces, to, from));
            assertFalse(GroundSupport.covers(faces, from, across));
            assertFalse(GroundSupport.covers(faces, across, from));
        }
    }

    @Test public void consecutiveShapesCoverOneBlockButAMillionthBlockGapBreaksTheTrace() throws Exception {
        try (var world = new TestTerrain()) {
            var from = new Vec3d(-.9, 64, -.9);
            var to = new Vec3d(-.1, 64, -.1);
            for (double seam : new double[]{-.512, -.511999}) {
                var faces = List.of(new Box3d(-1, 63, -1, -.512, 64, 0),
                        new Box3d(seam, 63, -1, 0, 64, 0));
                world.blocks.put(new Coords(-1, 63, -1), faces);
                var check = new Clearance(world.snapshot());
                if (seam == -.512) {
                    assertNull(check.walk(from, to));
                    assertNull(GroundSupport.firstGap(faces, from, to));
                } else {
                    assertEquals(UNSUPPORTED, check.walk(from, to));
                    assertEquals(-.512, GroundSupport.firstGap(faces, from, to).x(), 1.e-12);
                    assertEquals(seam, GroundSupport.firstGap(faces, to, from).x(), 1.e-12);
                }
                // An exact maximum edge belongs to the next block, even when the body overlaps.
                var edge = new Vec3d(0, 64, -.1);
                assertEquals(edge, GroundSupport.firstGap(faces, to, edge));
                assertEquals(edge, GroundSupport.firstGap(faces, edge, to));
                assertFalse(GroundSupport.covers(faces, edge, edge));
            }
        }
    }
}
