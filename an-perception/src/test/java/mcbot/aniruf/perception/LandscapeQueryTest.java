package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import mcbot.aniruf.perception.block.domain.BlockDetails;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.environment.LandscapeQuery;
import mcbot.aniruf.perception.environment.domain.LandscapeParam;
import mcbot.aniruf.perception.environment.domain.LandscapeResult;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot.Ray;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.environment.WorldEnvironmentRead;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

public class LandscapeQueryTest extends ObservationFixture {
    private final BlockRef door = new BlockRef("world", new Coords(0, 2, 3));
    private final ClimateResult climate = new ClimateResult(TerrainStatus.LOADED, "minecraft:plains",
            .8f, false, 4, true, false, "none");
    private int casts, pieces;
    private final WorldEnvironmentRead environment = new WorldEnvironmentRead() {
        public ClimateResult climate(BlockRef at) {
            assertSame(server, Thread.currentThread());
            assertEquals(new Coords(0, 1, 0), at.block());
            return climate;
        }

        public Optional<String> coveringPiece(BlockRef at) {
            assertSame(server, Thread.currentThread());
            assertEquals(door, at);
            pieces++;
            return Optional.of("minecraft:village_plains");
        }
    };

    @Test public void visibleFeaturesOnlyAndUnknownRaysAreNotOpenings() throws Exception {
        landmarkTypes.put(door, "minecraft:oak_door");
        var query = new LandscapeQuery(posture, block, request -> {
            casts++;
            assertSame(server, Thread.currentThread());
            assertEquals(VecCoords.of(0, 2.6, 0), request.getFrom());
            assertEquals(16, request.getMaxRange(), 0);
            var dir = request.getDirection();
            if (dir.z() > .99) return new RaycastResult(RaycastHitKind.BLOCK, VecCoords.of(0, 2.6, 3), 3,
                    Optional.of(door), Optional.empty(), Optional.of(InteractBlockFace.NORTH));
            return new RaycastResult(RaycastHitKind.UNLOADED, request.getFrom(), 0, Optional.empty(), Optional.empty());
        }, environment);
        var result = run(query);
        assertEquals(36, casts);
        assertEquals(35, result.getUnknownRays().intValue());
        assertTrue(result.isTruncated());
        assertTrue(result.getOpenings().isEmpty());
        assertNull(result.getSurface());
        assertEquals(1, result.getFeatures().size());
        assertEquals("minecraft:village_plains", result.getFeatures().get(0).getOverlappingPiece());
        assertEquals(1, pieces);
        assertEquals(1, inspections);
        assertEquals(climate, result.getClimate());
        assertNotSame(climate, result.getClimate());
    }

    private LandscapeResult run(LandscapeQuery query) throws Exception {
        var future = queue.submit(query, new LandscapeParam(24d));
        for (int tick = 1; tick <= 100 && !future.isDone(); tick++) {
            queue.tick(tick);
            Thread.sleep(2);
        }
        return future.get(2, TimeUnit.SECONDS);
    }

    @Test public void steepPitchStillSamplesTheActualSightLine() throws Exception {
        pitch = -90;
        var result = run(new LandscapeQuery(posture, block, request -> {
            casts++;
            assertEquals(1d, request.getDirection().y(), 1e-8);
            return new RaycastResult(RaycastHitKind.MISS, request.getFrom(), 0, Optional.empty(), Optional.empty());
        }, environment));
        assertEquals(1, casts);
        assertTrue(result.getOpenings().isEmpty());
        assertNull(result.getSurface());
    }

    @Test public void noViewKeepsOnlyClimate() throws Exception {
        yaw = null;
        var result = run(new LandscapeQuery(posture, block, request -> {
            throw new AssertionError("No observer direction");
        }, environment));
        assertEquals(climate, result.getClimate());
        assertTrue(result.isTruncated());
        assertTrue(result.getFeatures().isEmpty());
    }

    @Test public void turningDuringDeferredReadDiscardsStaleGeometry() throws Exception {
        landmarkTypes.put(door, "minecraft:oak_door");
        var query = new LandscapeQuery(posture, block, request -> {
            casts++;
            return new RaycastResult(RaycastHitKind.BLOCK, VecCoords.of(0, 2.6, 3), 3,
                    Optional.of(door), Optional.empty());
        }, environment);
        AnirufQuery<LandscapeParam, LandscapeResult> limited = param -> {
            var scan = query.start(param.getRadius());
            return frame -> scan.sample(frame, () -> casts == 0)
                    ? QueryStep.compute(scan.snapshot(), LandscapeQuery::analyze) : QueryStep.defer();
        };
        var future = queue.submit(limited, new LandscapeParam(8d));
        queue.tick(1);
        assertEquals(1, casts);
        assertFalse(future.isDone());
        yaw = 90f;
        for (int tick = 2; tick <= 100 && !future.isDone(); tick++) {
            queue.tick(tick);
            Thread.sleep(2);
        }
        var result = future.get(2, TimeUnit.SECONDS);
        assertTrue(result.isTruncated());
        assertTrue(result.getFeatures().isEmpty());
        assertEquals(1, casts);
    }

    @Test public void onlyMeasuredCoveredGapsWithDividerSuggestAFork() {
        var rays = new ArrayList<Ray>();
        for (int angle : new int[]{-15, 15}) {
            rays.add(new Ray(angle, 0d, 9d, null, null, null, null));
            rays.add(hit(angle, -20, angle < 0 ? 1 : -1, InteractBlockFace.UP));
            rays.add(hit(angle, 20, 4, InteractBlockFace.DOWN));
        }
        rays.add(hit(-15, -45, 1, InteractBlockFace.UP));
        var open = analyze(rays);
        assertEquals(2, open.getOpenings().size());
        assertEquals(2, open.getSurface().getColumns().intValue());
        assertEquals(2d, open.getSurface().getRelief(), 0);
        assertEquals(Boolean.FALSE, open.getSurface().getLevelWithinHalfBlock());
        assertEquals(new Coords(1, -2, 4), open.getSurface().getLowPoint());
        assertTrue(open.getPossibleForks().isEmpty());
        assertTrue(open.getFeatures().isEmpty());
        rays.add(hit(0, 0, 2.6, InteractBlockFace.NORTH));
        assertEquals(1, analyze(rays).getPossibleForks().size());
        rays.remove(2);
        assertTrue(analyze(rays).getPossibleForks().isEmpty());
    }

    @Test public void nativeTagsAndPropertiesAreEvidenceWithoutGeneratedOrigin() {
        var view = new BlockView(door, TerrainStatus.LOADED, false, "example:entry",
                new BlockDetails(Map.of("facing", "south", "open", "true"), List.of("minecraft:doors"),
                        null, 1f, 15, 0));
        var ray = new Ray(0, 0d, 3d, VecCoords.of(0, 2.6, 3), InteractBlockFace.NORTH, view, null);
        var result = analyze(List.of(ray, ray));
        assertEquals(1, result.getFeatures().size());
        var feature = result.getFeatures().get(0);
        assertEquals("true", feature.getOpen());
        assertEquals("south", feature.getFacing());
        assertNull(feature.getOverlappingPiece());
    }

    private LandscapeResult analyze(List<Ray> rays) {
        return LandscapeQuery.analyze(new LandscapeSnapshot(1L, 1L, climate, 1d, List.copyOf(rays), 0, false));
    }

    private static Ray hit(int angle, double elevation, double y, InteractBlockFace face) {
        int x = Integer.signum(angle);
        var ref = new BlockRef("world", new Coords(x, (int) y - (face == InteractBlockFace.UP ? 1 : 0), 4));
        var view = new BlockView(ref, TerrainStatus.LOADED, false, "minecraft:stone", null);
        return new Ray(angle, elevation, 4d, VecCoords.of(x, y, 4), face, view, null);
    }
}
