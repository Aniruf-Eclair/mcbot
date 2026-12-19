package mcbot.aniruf.query;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.aniruf.collision.CollisionQuery;
import mcbot.aniruf.collision.domain.CollisionParam;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.posture.domain.PostureParam;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.reach.ReachQuery;
import mcbot.aniruf.reach.domain.ReachParam;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionPick;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.collision.domain.CollisionShapeResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

import static org.junit.Assert.*;

public class CompanionQueriesTest {
    private final AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "overworld"));
    private final Box3d bounds = new Box3d(0.143, 65.5, 0.3, 0.743, 67.0, 0.9);
    private final AtomicInteger geometries = new AtomicInteger();
    private final AtomicInteger effects = new AtomicInteger();
    private final EntityDetailRead details = new EntityDetailRead() {
        @Override public EntityGeometryView geometry(EntityRef entity) {
            assertEquals(self.entity(), entity);
            geometries.incrementAndGet();
            return new EntityGeometryView("crouching", 0.6f, 1.5f, 1.27f, bounds);
        }
        @Override public Optional<List<EntityEffectView>> effects(EntityRef entity) {
            assertEquals(self.entity(), entity);
            effects.incrementAndGet();
            return Optional.of(List.of(new EntityEffectView("speed", 1, 100, false, true, false)));
        }
        @Override public Optional<EntityEquipmentView> equipment(EntityRef entity) { throw new AssertionError(); }
        @Override public Optional<AnirufItemStackView> droppedItem(EntityRef entity) { throw new AssertionError(); }
    };

    @Test
    public void statusReadsOnlyRequestedDetailsAndNeverSharesMutableResults() {
        var reads = new AtomicInteger();
        var status = new StatusQuery(ref -> {
            reads.incrementAndGet();
            assertSame(self, ref);
            var result = new AnirufStatusResult();
            result.setFoodLevel(11);
            result.setAirSupply(-5);
            return result;
        }, details);
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var brief = queue.submit(status, new StatusParam(false));
            queue.tick(20);
            assertNull(brief.join().getEffects());
            assertEquals(0, effects.get());
            var a = queue.submit(status, new StatusParam(true));
            var b = queue.submit(status, new StatusParam(true));
            queue.tick(21);
            assertEquals(2, reads.get());
            assertEquals(1, effects.get());
            assertEquals(Integer.valueOf(-5), a.join().getAirSupply());
            assertEquals("speed", a.join().getEffects().get(0).getEffectId());
            assertThrows(UnsupportedOperationException.class, () -> a.join().getEffects().clear());
            a.join().setTimestamp(123L);
            assertNull(b.join().getTimestamp());
            assertEquals(Long.valueOf(21), b.join().getSampleTick());
        }
    }

    private CollisionQuery collision(PostureQuery posture, List<CollisionQueryParam> probes) {
        return new CollisionQuery(posture, new WorldCollisionRead() {
            @Override public CollisionShapeResult shape(CollisionShapeParam param) { throw new AssertionError(); }
            @Override public CollisionQueryResult query(CollisionQueryParam param) {
                probes.add(param);
                assertEquals(self.entity(), param.getActor());
                assertEquals(self.dimensionKey(), param.getDimensionKey());
                return param.getBox().equals(bounds)
                        ? new CollisionQueryResult(TerrainStatus.LOADED, false, false,
                                List.of(new Box3d(0, 65, 0, 1, 65.5, 1)))
                        : new CollisionQueryResult(TerrainStatus.UNLOADED, null, null, null);
            }
        });
    }

    @Test
    public void collisionUsesTheExactPoseAndActorAndPreservesUnknownSpace() {
        var posture = new PostureQuery(ref -> new EntitySnapshot(ref, true,
                new EntityPlacement(new VecCoords(0.4, 65.5, 0.6), new Coords(0, 65, 0), 30, 1),
                new EntityIdentity(ref.uuid(), "self", "player"),
                new EntityKinematics(new VecCoords(0.1, 0, 0), true, false, false),
                Optional.empty(), Optional.empty()), details);
        var probes = new ArrayList<CollisionQueryParam>();
        var collision = collision(posture, probes);
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var body = queue.submit(posture, new PostureParam(true));
            var current = queue.submit(collision, new CollisionParam(null, 0.0));
            var duplicate = queue.submit(collision, new CollisionParam(null, 0.0));
            var moved = queue.submit(collision, new CollisionParam(new VecCoords(3, 70, 1), 0.5));
            queue.tick(30);
            assertEquals(1, geometries.get());
            assertEquals(2, probes.size());
            assertEquals("crouching", body.join().getGeometry().getPose());
            assertEquals(0.1, body.join().getSnapshot().kinematics().velocity().x(), 0);
            assertEquals(bounds, current.join().getBounds());
            assertEquals(current.join(), duplicate.join());
            assertEquals(65.5, current.join().getSupports().get(0).maxY(), 0);
            assertEquals(0.5, probes.get(1).getSupportDepth(), 0);
            assertEquals(2.7, moved.join().getBounds().minX(), 1e-10);
            assertEquals(71.5, moved.join().getBounds().maxY(), 0);
            assertEquals(TerrainStatus.UNLOADED, moved.join().getStatus());
            assertNull(moved.join().getBlockCollision());
            assertNull(moved.join().getSupports());
        }
    }

    @Test
    public void deepCollisionSweepsIncludeTheHaloInTheSharedTickBudget() {
        var probes = new ArrayList<CollisionQueryParam>();
        var query = collision(new PostureQuery(ref -> { throw new AssertionError(); }, details), probes);
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var requests = new ArrayList<CompletableFuture<?>>();
            for (int i = 0; i < 64; i++) {
                requests.add(queue.submit(query, new CollisionParam(new VecCoords(i + .5, 64, .5), 64d)));
            }
            var all = CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new));
            int cellsPerProbe = 3 * 3 * 69;
            int perTick = (QueryLimits.UNITS_PER_TICK - QueryLimits.PENDING) / cellsPerProbe;
            for (int tick = 1; tick <= 64 && !all.isDone(); tick++) {
                queue.tick(tick);
                assertEquals(Math.min(64, tick * perTick), probes.size());
            }
            assertTrue(all.isDone());
            all.join();
        }
    }

    @Test
    public void oversizedCollisionFailsImmediatelyWhileDuplicatesUseTheCachedSample() {
        var probes = new ArrayList<CollisionQueryParam>();
        var posture = new PostureQuery(ref -> { throw new AssertionError(); }, details);
        var query = collision(posture, probes);
        var feet = new VecCoords(.5, 64, .5);
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var oversized = queue.submit(query, new CollisionParam(feet, 216d)); // 1,989 cells
            var overflow = queue.submit(query, new CollisionParam(feet, Double.MAX_VALUE));
            var first = queue.submit(query, new CollisionParam(feet, 215d)); // 1,980 cells
            var same = queue.submit(query, new CollisionParam(feet, 215d));
            var light = queue.submit(posture, new PostureParam(false));
            queue.tick(1);
            for (var failure : List.of(oversized, overflow)) {
                assertTrue(failure.isCompletedExceptionally());
                assertTrue(assertThrows(CompletionException.class, failure::join).getCause() instanceof AnirufException);
            }
            assertTrue(first.isDone() && same.isDone() && light.isDone());
            assertEquals(first.join(), same.join());
            assertEquals(1, probes.size());
        }
    }

    @Test
    public void distinctFieldScansYieldButIdenticalReadsAndCrosshairPicksStillFit() {
        var ranges = new ArrayList<Double>();
        var vision = new VisionQuery(probe -> {
            ranges.add(probe.getMaxRange());
            return new VisionQueryResult(new VecCoords(0, 0, 0), 0, 0,
                    Optional.empty(), List.of(), List.of());
        });
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var first = queue.submit(vision, new VisionParam(10d, null, null, 0, 10, false, null));
            var second = queue.submit(vision, new VisionParam(11d, null, null, 0, 10, false, null));
            var same = queue.submit(vision, new VisionParam(10d, null, null, 0, 10, false, null));
            var pick = queue.submit(vision, new VisionParam(4d, null, null, 0, 0, true, null));
            queue.tick(1);
            assertEquals(List.of(10d, 4d), ranges);
            assertTrue(first.isDone());
            assertFalse(second.isDone());
            assertTrue(same.isDone());
            assertTrue(pick.isDone());
            queue.tick(2);
            assertEquals(List.of(10d, 4d, 11d), ranges);
            assertEquals(Long.valueOf(2), second.join().getSampleTick());
            var combined = queue.submit(vision, new VisionParam(12d, null, null, 5, 10, true, null));
            var light = queue.submit(vision, new VisionParam(3d, null, null, 0, 0, true, null));
            queue.tick(3);
            assertTrue(combined.isDone());
            assertTrue(light.isDone());
        }
    }

    @Test
    public void reachSharesTargetedLineOfSightWithoutOverwritingTheCrosshairOrView() {
        var reads = new AtomicInteger();
        var target = new BlockRef(self.dimensionKey(), new Coords(3, 67, 0));
        var eye = new VecCoords(0.443, 66.77, 0.6);
        var faces = new EnumMap<InteractBlockFace, VecCoords>(InteractBlockFace.class);
        faces.put(InteractBlockFace.WEST, new VecCoords(3, 67, 0.6));
        var vision = new VisionQuery(probe -> {
            reads.incrementAndGet();
            assertEquals(self.entity(), probe.getObserver());
            assertTrue(probe.isCheckLineOfSight());
            assertNull(probe.getEyeOverride());
            assertNull(probe.getYawOverride());
            assertNull(probe.getPitchOverride());
            var pick = probe.isPickRay() ? Optional.of(VisionPick.miss()) : Optional.<VisionPick>empty();
            return new VisionQueryResult(eye, 20, 0, pick, List.of(),
                    target.equals(probe.getBlockTarget()) && probe.getMaxRange() >= 2.57
                            ? List.of(new VisionBlockHit(target, 2.57, faces)) : List.of());
        });
        var reach = new ReachQuery(vision);
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var param = new VisionParam(4.0, null, null, 0, 0, false, target);
            param.setTimestamp(123L);
            var visible = queue.submit(vision, param);
            var far = queue.submit(reach, new ReachParam(target, 4.0));
            var near = queue.submit(reach, new ReachParam(target, 2.0));
            var pick = queue.submit(vision, new VisionParam(4.0, null, null, 0, 0, true, null));
            queue.tick(40);
            faces.clear();
            assertEquals(3, reads.get());
            assertTrue(far.join().isReachable());
            assertTrue(far.join().getFaces().containsKey(InteractBlockFace.WEST));
            assertEquals(eye, far.join().getEye());
            assertEquals(2.57, far.join().getDistance(), 0);
            assertFalse(near.join().isReachable());
            assertNull(near.join().getDistance());
            assertTrue(pick.join().getObservation().pick().isPresent());
            assertFalse(visible.join().getObservation().pick().isPresent());
            assertThrows(UnsupportedOperationException.class, () -> far.join().getFaces().clear());
        }
    }
}
