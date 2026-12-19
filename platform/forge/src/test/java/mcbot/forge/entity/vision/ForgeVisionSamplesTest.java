package mcbot.forge.entity.vision;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.LookOrientation;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.BlockRaySlice;
import mcbot.platform.api.entity.vision.EntityRayBudget;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionMarginParam;
import mcbot.platform.api.entity.vision.domain.VisionPickKind;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import net.minecraft.world.phys.AABB;
import org.junit.Test;

public class ForgeVisionSamplesTest {
    private static final String DIM = "minecraft:overworld";
    private static final EntityRef SELF = new EntityRef(UUID.randomUUID(), DIM);
    private static final EntityRef OTHER = new EntityRef(UUID.randomUUID(), DIM);
    private static final BlockRef TARGET = new BlockRef(DIM, new Coords(0, 0, 4));
    private static final VecCoords EYE = new VecCoords(0.5, 0.5, 0.5);
    private final VisionQueryParam query = new VisionQueryParam(SELF);

    public ForgeVisionSamplesTest() {
        query.setMaxRange(8);
        query.setMaxHits(1);
        query.setCheckLineOfSight(true);
    }

    @Test
    public void peripheralRequiresClearRayAndCannotConsumePrimaryBudget() {
        query.setHalfHorizontalFov(60f);
        query.setHalfVerticalFov(45f);
        query.setMargin(new VisionMarginParam(75f, 6d, 8));
        var side = new AABB(6.9, .4, 2.8, 7.1, .6, 3.0); // about 70 degrees, beyond intuition
        var seen = read(ForgeVisionSamplesTest::clear, side);
        assertTrue(seen.entityHits().isEmpty());
        assertTrue(seen.supplement().getContacts().get(0).isPeripheral());
        assertTrue(read(ray -> block(TARGET, InteractBlockFace.UP), side).supplement().getContacts().isEmpty());
        var rear = new AABB(0, 0, -3, 1, 1, -2);
        var contact = read(ray -> block(TARGET, InteractBlockFace.UP), rear).supplement().getContacts().get(0);
        assertTrue(contact.isBlocked());
        assertFalse(contact.isPeripheral());
        var budget = new EntityRayBudget(1);
        query.setEntityRayBudget(budget);
        var front = new EntityRef(UUID.randomUUID(), DIM);
        var mixed = new ForgeVisionSamples(query, EYE, 0, 0, ForgeVisionSamplesTest::clear).query(
                ignored -> new WorldEntitiesQueryResult(List.of(new WorldEntityRefEntry(OTHER, Optional.empty()),
                        new WorldEntityRefEntry(front, Optional.empty()))),
                Function.identity(), ref -> ref.equals(front) ? new AABB(0, 0, 4, 1, 1, 5) : side, ref -> null);
        assertEquals(front, mixed.entityHits().get(0).entity());
        assertTrue(mixed.supplement().isPartial());
        assertFalse(budget.isTruncated());
        assertEquals(1, budget.getUsed());
    }

    @Test
    public void samplesOwnLookOnConfirmedHitWithoutAnotherRay() {
        var budget = new EntityRayBudget(1);
        query.setEntityRayBudget(budget);
        var look = LookOrientation.fromAngles(90, 30);
        var result = new ForgeVisionSamples(query, EYE, 0, 0, ForgeVisionSamplesTest::clear).query(
                ignored -> new WorldEntitiesQueryResult(List.of(new WorldEntityRefEntry(OTHER, Optional.empty()))),
                Function.identity(), ref -> new AABB(0, 0, 4, 1, 1, 5), ref -> null, ref -> true,
                (ref, contact) -> {}, ref -> {
                    assertEquals(OTHER, ref);
                    assertEquals(1, budget.getUsed());
                    return look;
                });
        assertEquals(1, budget.getUsed());
        assertEquals(look, result.entityHits().get(0).look());
    }

    private VisionQueryResult read(WorldRaycastRead rays, AABB bounds) {
        ForgeVisionRead.validate(query);
        return new ForgeVisionSamples(query, EYE, 0, 0, rays).query(request -> {
            assertNotNull("No broad phase for pick or block-only queries", bounds);
            assertEquals(SELF, request.getExclude());
            double range = query.getMaxRange();
            assertTrue(request.getMin().x() <= EYE.x() - range && request.getMax().x() >= EYE.x() + range);
            assertTrue(request.getMin().z() <= EYE.z() - range && request.getMax().z() >= EYE.z() + range);
            assertEquals(Integer.valueOf(VisionLimits.MAX_ENTITY_CANDIDATES), request.getLimit());
            return new WorldEntitiesQueryResult(List.of(new WorldEntityRefEntry(SELF, Optional.empty()),
                    new WorldEntityRefEntry(OTHER, Optional.empty())));
        }, Function.identity(), ref -> {
            assertEquals(OTHER, ref);
            return bounds;
        }, ref -> null);
    }

    private static RaycastResult clear(RaycastParam ray) {
        assertEquals(SELF, ray.getObserver());
        return new RaycastResult(RaycastHitKind.MISS, EYE, 0, Optional.empty(), Optional.empty());
    }

    private static RaycastResult block(BlockRef block, InteractBlockFace face) {
        return new RaycastResult(RaycastHitKind.BLOCK, new VecCoords(0.5, 0.5, 4), 3.5,
                Optional.of(block), Optional.empty(), Optional.of(face));
    }

    @Test
    public void onlyVisibleCandidatesSupplyHostilityWithoutExtraQueriesOrRays() {
        var near = new EntityRef(UUID.randomUUID(), DIM);
        var unknown = new EntityRef(UUID.randomUUID(), DIM);
        var rear = new EntityRef(UUID.randomUUID(), DIM);
        var candidates = List.of(OTHER, rear, unknown, near);
        var boxes = Map.of(OTHER, new AABB(0, 0, 6, 1, 2, 7),
                near, new AABB(0, 0, 2, 1, 2, 3),
                unknown, new AABB(0, 0, 4, 1, 2, 5),
                rear, new AABB(0, 0, -3, 1, 2, -2));
        var hostility = Map.of(boxes.get(OTHER), true, boxes.get(near), false);
        var resolved = new ArrayList<EntityRef>();
        var checked = new ArrayList<AABB>();
        var queries = new AtomicInteger();
        var casts = new AtomicInteger();
        query.setMaxHits(3);
        query.setHalfHorizontalFov(70f);
        query.setEntityRayBudget(new EntityRayBudget(3));
        var result = new ForgeVisionSamples(query, EYE, 0, 0, ray -> {
            casts.incrementAndGet();
            return clear(ray);
        }).query(request -> {
            queries.incrementAndGet();
            return new WorldEntitiesQueryResult(candidates.stream()
                    .map(ref -> new WorldEntityRefEntry(ref, Optional.empty())).toList());
        }, ref -> {
            resolved.add(ref);
            return boxes.get(ref);
        }, Function.identity(), box -> {
            checked.add(box);
            return hostility.get(box);
        });
        assertEquals(1, queries.get());
        assertEquals(candidates, resolved);
        assertEquals(List.of(boxes.get(OTHER), boxes.get(unknown), boxes.get(near)), checked);
        assertEquals(3, casts.get());
        assertFalse(query.getEntityRayBudget().isTruncated());
        var hits = result.entityHits();
        assertEquals(List.of(near, unknown, OTHER), hits.stream().map(VisionEntityHit::entity).toList());
        assertEquals(Boolean.FALSE, hits.get(0).hostileToObserver());
        assertNull(hits.get(1).hostileToObserver());
        assertEquals(Boolean.TRUE, hits.get(2).hostileToObserver());
    }

    @Test
    public void lateralAndRearCandidatesRespectFovAndRange() {
        var side = new AABB(5, 0, 3, 6, 1, 4);
        var rear = new AABB(0, 0, -5, 1, 1, -4);
        query.setHalfHorizontalFov(70f);
        assertEquals(1, read(ForgeVisionSamplesTest::clear, side).entityHits().size());
        assertTrue(read(ForgeVisionSamplesTest::clear, rear).entityHits().isEmpty());
        query.setHalfHorizontalFov(null);
        assertEquals(1, read(ForgeVisionSamplesTest::clear, rear).entityHits().size());
        query.setHalfVerticalFov(15f);
        assertTrue(read(ForgeVisionSamplesTest::clear, new AABB(0, 4, 2, 1, 5, 3)).entityHits().isEmpty());
        query.setMaxRange(3);
        assertTrue(read(ForgeVisionSamplesTest::clear, side).entityHits().isEmpty());
    }

    @Test
    public void partialCoverAdmitsExposedSampleAndUnknownTerrainIsOpaque() {
        var box = new AABB(0, 0, 5, 1, 2, 6);
        var result = read(ray -> ray.getTo().y() > 1.5 ? clear(ray) : block(TARGET, InteractBlockFace.NORTH), box);
        assertTrue(result.entityHits().get(0).hitPos().y() > 1.5);
        assertTrue(read(ray -> block(TARGET, InteractBlockFace.NORTH), box).entityHits().isEmpty());
        assertTrue(read(ray -> new RaycastResult(RaycastHitKind.UNLOADED, EYE, 0,
                Optional.empty(), Optional.empty()), box).entityHits().isEmpty());
        query.setCheckLineOfSight(false);
        assertEquals(1, read(ray -> { throw new AssertionError(); }, box).entityHits().size());
    }

    @Test
    public void onlyADeniedLineOfSightProbeMarksTheScanPartial() {
        var box = new AABB(0, 0, 5, 1, 2, 6);
        var count = new AtomicInteger();
        WorldRaycastRead wall = ray -> {
            count.incrementAndGet();
            return block(TARGET, InteractBlockFace.NORTH);
        };
        query.setEntityRayBudget(new EntityRayBudget(10));
        assertTrue(read(wall, box).entityHits().isEmpty());
        assertEquals(10, count.get());
        assertFalse(query.getEntityRayBudget().isTruncated());

        count.set(0);
        query.setEntityRayBudget(new EntityRayBudget(9));
        assertTrue(read(wall, box).entityHits().isEmpty());
        assertEquals(9, count.get());
        assertTrue(query.getEntityRayBudget().isTruncated());

        query.setEntityRayBudget(new EntityRayBudget(0));
        query.setHalfHorizontalFov(30f);
        assertTrue(read(wall, new AABB(0, 0, -6, 1, 2, -5)).entityHits().isEmpty());
        assertEquals(9, count.get());
        assertFalse(query.getEntityRayBudget().isTruncated());
    }

    @Test
    public void expiredEntityBudgetStopsAtTheNextProbeAndSkipsAnExpiredBroadPhase() {
        var box = new AABB(0, 0, 5, 1, 2, 6);
        var casts = new AtomicInteger();
        var budget = new EntityRayBudget(10, () -> casts.get() < 3);
        query.setEntityRayBudget(budget);
        var hits = read(ray -> {
            casts.incrementAndGet();
            return block(TARGET, InteractBlockFace.NORTH);
        }, box).entityHits();
        assertTrue(hits.isEmpty());
        assertTrue(budget.isTruncated());
        assertEquals(3, casts.get());
        assertEquals(3, budget.getUsed());

        query.setEntityRayBudget(new EntityRayBudget(10, () -> false));
        assertTrue(read(ray -> { throw new AssertionError(); }, null).entityHits().isEmpty());
        assertTrue(query.getEntityRayBudget().isTruncated());
        assertEquals(0, query.getEntityRayBudget().getUsed());
    }

    @Test
    public void crowdedVisionAndPickShareTheTickWithoutExceedingTheRayBudget() {
        var crowd = new ArrayList<WorldEntityRefEntry>();
        for (int i = 0; i < VisionLimits.MAX_ENTITY_CANDIDATES; i++) {
            crowd.add(new WorldEntityRefEntry(new EntityRef(new UUID(0, i), DIM), Optional.empty()));
        }
        var box = new AABB(0, 0, 5, 1, 2, 6);
        var casts = new AtomicInteger();
        var vision = new VisionQuery(probe -> new ForgeVisionSamples(probe, EYE, 0, 0, ray -> {
            casts.incrementAndGet();
            return block(TARGET, InteractBlockFace.NORTH);
        }).query(request -> new WorldEntitiesQueryResult(crowd), ref -> box, Function.identity(),
                ignored -> { throw new AssertionError("Occluded candidates have no visible hit"); }));
        var self = new AnirufRef(SELF);
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var field = new VisionParam(8d, null, null, 2, 1, true, null);
            var scan = queue.submit(vision, field);
            var duplicate = queue.submit(vision, field);
            var pick = queue.submit(vision, new VisionParam(8d, null, null, 0, 0, true, null));
            queue.tick(1);
            assertTrue(scan.isDone() && duplicate.isDone() && pick.isDone());
            // One grid point duplicates the centre, so the extra light pick fits in that ray.
            assertEquals(QueryLimits.UNITS_PER_TICK - QueryLimits.PENDING, casts.get());
            assertEquals(scan.join(), duplicate.join());
            assertTrue(duplicate.join().isEntityRaysTruncated());
            assertTrue(scan.join().getObservation().pick().isPresent());
            assertEquals(1, scan.join().getObservation().blockHits().size());
            assertTrue(pick.join().getObservation().pick().isPresent());
            assertFalse(pick.join().isEntityRaysTruncated());

            casts.set(0);
            var target = queue.submit(vision, new VisionParam(8d, null, null, 2, 0, true, TARGET));
            queue.tick(2);
            assertTrue(target.isDone());
            assertEquals(QueryLimits.ENTITY_RAYS_PER_SCAN + 54 + 1, casts.get());
            assertTrue(target.join().isEntityRaysTruncated());
            assertEquals(TARGET, target.join().getObservation().blockHits().get(0).getBlock());
        }
    }

    @Test
    public void pickOnlyUsesOnePreciseRayAndExcludesSelf() {
        query.setMaxHits(0);
        query.setPickRay(true);
        AtomicInteger casts = new AtomicInteger();
        var result = new ForgeVisionSamples(query, EYE, 1, 0, ray -> {
            assertTrue(ray.isHitEntities());
            assertEquals(SELF, ray.getObserver());
            assertEquals(EYE.x() - 8 * Math.sin(Math.toRadians(1)), ray.getTo().x(), 1e-10);
            casts.incrementAndGet();
            return block(TARGET, InteractBlockFace.NORTH);
        }).query(unused -> { throw new AssertionError(); }, Function.identity(),
                unused -> { throw new AssertionError(); }, unused -> { throw new AssertionError(); });
        assertEquals(1, casts.get());
        assertEquals(VisionPickKind.BLOCK, result.pick().get().kind());
        assertTrue(result.blockHits().isEmpty());
    }

    @Test
    public void targetedScanRejectsObstructionAndDeduplicatesVisibleFaces() {
        query.setMaxHits(0);
        query.setBlockTarget(TARGET);
        var wall = new BlockRef(DIM, new Coords(0, 0, 2));
        AtomicInteger casts = new AtomicInteger();
        var hits = read(ray -> {
            assertFalse(ray.isHitEntities());
            assertEquals(SELF, ray.getObserver());
            casts.incrementAndGet();
            return ray.getTo().y() > 0.8 ? block(TARGET, InteractBlockFace.NORTH) :
                    block(wall, InteractBlockFace.NORTH);
        }, null).blockHits();
        assertEquals(54, casts.get());
        assertEquals(1, hits.size());
        assertEquals(TARGET, hits.get(0).getBlock());
        assertEquals(1, hits.get(0).getFaces().size());
        assertTrue(hits.get(0).getFaces().containsKey(InteractBlockFace.NORTH));
        assertTrue(read(ray -> block(wall, InteractBlockFace.NORTH), null).blockHits().isEmpty());
        query.setMaxRange(1);
        assertTrue(read(ray -> { throw new AssertionError(); }, null).blockHits().isEmpty());
    }

    @Test
    public void fieldScanUsesBoundedRaysAndCombinesFacesByBlock() {
        query.setMaxHits(0);
        query.setMaxBlockHits(1);
        query.setHalfHorizontalFov(45f);
        query.setHalfVerticalFov(0f);
        AtomicInteger casts = new AtomicInteger();
        var hits = read(ray -> {
            casts.incrementAndGet();
            assertEquals(EYE.y(), ray.getTo().y(), 1e-8);
            assertTrue(ray.getTo().z() > EYE.z());
            return block(TARGET, ray.getTo().x() > EYE.x() ? InteractBlockFace.WEST : InteractBlockFace.NORTH);
        }, null).blockHits();
        assertTrue(casts.get() <= VisionLimits.HORIZONTAL_STEPS + 2);
        assertEquals(1, hits.size());
        assertEquals(2, hits.get(0).getFaces().size());
        query.setHalfHorizontalFov(0f);
        casts.set(0);
        assertTrue(read(ray -> { casts.incrementAndGet(); return clear(ray); }, null).blockHits().isEmpty());
        assertEquals(1, casts.get());
    }

    @Test
    public void timedSlicesCoverTheSameFieldOnceAndRetainTheNearestPointPerFace() {
        query.setMaxHits(0);
        query.setMaxBlockHits(64);
        query.setHalfHorizontalFov(60f);
        query.setHalfVerticalFov(45f);
        var seen = new HashSet<VecCoords>();
        WorldRaycastRead rays = ray -> {
            var end = ray.getTo();
            assertTrue("Repeated ray " + end, seen.add(end));
            var point = new VecCoords(.5 + (end.x() - .5) / 32, .5 + (end.y() - .5) / 32, 4);
            var face = end.y() > EYE.y() ? InteractBlockFace.UP : InteractBlockFace.NORTH;
            return new RaycastResult(RaycastHitKind.BLOCK, point, distance(point), Optional.of(TARGET),
                    Optional.empty(), Optional.of(face), true);
        };
        var entire = read(rays, null).blockHits().get(0);
        assertEquals(Boolean.TRUE, entire.getHasBlockEntity());
        var expected = new HashSet<>(seen);
        assertEquals(49 * 25, expected.size());
        assertEquals(2, entire.getFaces().size());
        seen.clear();
        var faces = new EnumMap<InteractBlockFace, VecCoords>(InteractBlockFace.class);
        int offset = 0;
        while (true) {
            int before = seen.size();
            var slice = new BlockRaySlice(offset, 37, () -> before != 0 || seen.size() < 11);
            query.setBlockRaySlice(slice);
            var hits = read(rays, null).blockHits();
            assertTrue(slice.isSupported());
            assertTrue(slice.getNextOffset() > offset);
            assertEquals(seen.size() - before, slice.getUsed());
            if (before == 0) {
                assertEquals(11, slice.getUsed());
                assertTrue(seen.contains(new VecCoords(.5, .5, 8.5)));
                assertTrue(seen.stream().anyMatch(p -> p.y() > EYE.y() && p.x() > EYE.x()));
                assertTrue(seen.stream().anyMatch(p -> p.y() < EYE.y() && p.x() < EYE.x()));
            } else assertEquals(Math.min(37, expected.size() - before), slice.getUsed());
            assertEquals(1, hits.size());
            assertEquals(TARGET, hits.get(0).getBlock());
            assertEquals(Boolean.TRUE, hits.get(0).getHasBlockEntity());
            hits.get(0).getFaces().forEach((face, point) -> faces.merge(face, point,
                    (a, b) -> distance(a) <= distance(b) ? a : b));
            if (slice.isComplete()) break;
            offset = slice.getNextOffset();
        }
        assertEquals(expected, seen);
        assertEquals(entire.getFaces(), faces);
    }

    private static double distance(VecCoords point) {
        return Math.hypot(Math.hypot(point.x() - EYE.x(), point.z() - EYE.z()), point.y() - EYE.y());
    }

    @Test
    public void zeroCapacityLeavesTheFieldAtTheCentreAndPicksAndTargetsRemainIndependent() {
        query.setMaxHits(0);
        query.setMaxBlockHits(1);
        query.setHalfHorizontalFov(0f);
        query.setHalfVerticalFov(0f);
        for (var slice : List.of(new BlockRaySlice(0, 0, () -> true), new BlockRaySlice(0, 1, () -> false))) {
            query.setBlockRaySlice(slice);
            assertTrue(read(ray -> { throw new AssertionError(); }, null).blockHits().isEmpty());
            assertTrue(slice.isSupported());
            assertFalse(slice.isComplete());
            assertEquals(0, slice.getUsed());
            assertEquals(0, slice.getNextOffset());
        }
        var centre = new BlockRaySlice(0, 1, () -> true);
        query.setBlockRaySlice(centre);
        read(ForgeVisionSamplesTest::clear, null);
        assertEquals(1, centre.getUsed());
        assertTrue(centre.isComplete());

        var unused = new BlockRaySlice(0, 0, () -> false);
        query.setBlockRaySlice(unused);
        query.setHalfHorizontalFov(null);
        query.setHalfVerticalFov(null);
        query.setBlockTarget(TARGET);
        query.setPickRay(true);
        var casts = new AtomicInteger();
        read(ray -> { casts.incrementAndGet(); return clear(ray); }, null);
        assertEquals(55, casts.get());
        assertFalse(unused.isSupported());
    }

    @Test
    public void rejectsInvalidQueriesBeforeReadingTheWorld() {
        query.setMaxRange(Double.NaN);
        assertThrows(ForgeException.class, () -> ForgeVisionRead.validate(query));
        query.setMaxRange(VisionLimits.MAX_RANGE + 1);
        assertThrows(ForgeException.class, () -> ForgeVisionRead.validate(query));
        query.setMaxRange(8);
        query.setMaxBlockHits(-1);
        assertThrows(ForgeException.class, () -> ForgeVisionRead.validate(query));
        query.setMaxBlockHits(1);
        query.setBlockTarget(new BlockRef("other", TARGET.block()));
        assertThrows(ForgeException.class, () -> ForgeVisionRead.validate(query));
    }
}
