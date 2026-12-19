package mcbot.aniruf.vision;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.vision.domain.VisionSliceParam;
import mcbot.aniruf.vision.domain.VisionSliceResult;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.server.ServerIdleWindow;
import org.junit.Test;

public class VisionFieldTest implements VisionRead {
    private final Thread server = Thread.currentThread();
    private final AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "test"));
    private final VecCoords eye = new VecCoords(3.287, 65.621, 2.036);
    private final VisionParam request = new VisionParam(32d, 60f, 45f, 8, 512, false, null);
    private final VisionQuery vision = new VisionQuery(this);
    private final List<Integer> casts = new ArrayList<>();
    private final EnumMap<InteractBlockFace, VecCoords> faces = new EnumMap<>(InteractBlockFace.class);
    private int calls, entityRays;
    private int grid = 8;

    @Override public boolean supportsBlockRaySlices() { return true; }

    @Override public VisionQueryResult query(VisionQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.entity(), param.getObserver());
        assertTrue(param.isCheckLineOfSight());
        if (++calls == 1) {
            assertNull(param.getEyeOverride());
            assertNull(param.getYawOverride());
            assertNull(param.getPitchOverride());
        } else {
            assertEquals(eye, param.getEyeOverride());
            assertEquals(25f, param.getYawOverride(), 0f);
            assertEquals(-7f, param.getPitchOverride(), 0f);
        }
        var entities = param.getEntityRayBudget();
        if (entities != null) {
            while (entityRays < 12 && entities.tryAcquire()) entityRays++;
        } else assertEquals(0, param.getMaxHits());
        var slice = param.getBlockRaySlice();
        var hits = new ArrayList<VisionBlockHit>();
        if (slice != null) {
            int next = slice.getNextOffset();
            while (next < grid && slice.tryAcquire()) {
                casts.add(next++);
                if (next == 2) next++; // skip the grid slot identical to the crosshair
            }
            slice.finish(next, next == grid);
            faces.put(InteractBlockFace.NORTH, new VecCoords(3.2, 65.6, 5));
            hits.add(new VisionBlockHit(new BlockRef("test", new Coords(3, 65, 5)), 3d, faces, true));
        } else assertEquals(Integer.valueOf(0), param.getMaxBlockHits());
        return new VisionQueryResult(eye, 25, -7, Optional.empty(), List.of(), hits);
    }

    @Test public void timeLimitedTickAndIdlePrefixesResumeAtTheNextGridSlot() {
        var field = vision.startField(request);
        var limits = new VisionSliceParam(12, 0);
        var pieces = new ArrayList<VisionSliceResult>();
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var reply = queue.submit(ignored -> new QuerySampler<VisionSliceResult>() {
                @Override public QueryStep<VisionSliceResult> sample(QueryFrame frame) {
                    int initial = frame.remaining();
                    var result = field.read(frame, limits, () -> frame.tick() > 1 || casts.size() < 2).orElseThrow();
                    assertEquals(initial - result.getBlockRays(), frame.remaining());
                    pieces.add(result);
                    if (!result.isBlockComplete()) return QueryStep.defer();
                    assertTrue(field.read(frame, limits, () -> true).isEmpty());
                    return QueryStep.ready(result);
                }

                @Override public void prefetch(QueryFrame frame) {
                    pieces.add(field.read(frame, limits, () -> true).orElseThrow());
                }
            }, request);
            queue.tick(1);
            assertFalse(reply.isDone());
            assertEquals(List.of(0, 1), casts);
            queue.onIdle(new ServerIdleWindow() {
                @Override public long tick() { return 1; }
                @Override public boolean hasTime() { return casts.size() < 4; }
            });
            assertEquals(List.of(0, 1, 3, 4), casts);
            assertFalse(reply.isDone());
            queue.tick(2);
            assertTrue(reply.isDone());
            assertTrue(reply.join().isBlockComplete());
            assertEquals(List.of(0, 1, 3, 4, 5, 6, 7), casts);
            assertEquals(List.of(3, 5, 8), pieces.stream().map(VisionSliceResult::getNextOffset).toList());
            assertEquals(List.of(1L, 1L, 2L), pieces.stream().map(VisionSliceResult::getSampleTick).toList());
            assertEquals(3, calls);
            faces.clear();
            for (var part : pieces) {
                var hit = part.getObservation().blockHits().get(0);
                assertEquals(1, hit.getFaces().size());
                assertEquals(Boolean.TRUE, hit.getHasBlockEntity());
            }
        }
    }

    @Test public void entityDeadlineAndRemainingSliceBudgetAreIndependent() {
        var field = vision.startField(request);
        grid = 1000;
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var reply = queue.submit(ignored -> frame -> {
                var blockOnly = new VisionSliceParam(1000, 0);
                assertTrue(field.read(frame, blockOnly, () -> false).isEmpty());
                assertTrue(field.read(frame, new VisionSliceParam(0, 0), () -> true).isEmpty());
                assertEquals(0, calls);
                var entities = field.read(frame, new VisionSliceParam(0, 16), () -> entityRays < 3).orElseThrow();
                assertEquals(Integer.valueOf(3), entities.getEntityRays());
                assertTrue(entities.isEntityRaysTruncated());
                assertEquals(Integer.valueOf(0), entities.getNextOffset());
                assertFalse(entities.isBlockComplete());
                int remaining = frame.remaining();
                var blocks = field.read(frame, blockOnly, () -> true).orElseThrow();
                assertEquals(remaining, blocks.getBlockRays().intValue());
                assertTrue(blocks.getBlockRays() + entityRays <= QueryLimits.UNITS_PER_REQUEST);
                assertEquals(0, frame.remaining());
                assertTrue(field.read(frame, blockOnly, () -> true).isEmpty());
                return QueryStep.ready(blocks);
            }, request);
            queue.tick(1);
            assertTrue(reply.isDone());
            assertFalse(reply.join().isBlockComplete());
            assertEquals(2, calls);
        }
    }

    @Test public void legacyReaderRemainsSinglePassAndNewBindingCannotResumeOldGrid() {
        var legacy = new VisionQuery(param -> new VisionQueryResult(eye, 0, 0, Optional.empty(), List.of()));
        assertFalse(legacy.supportsBlockRaySlices());
        assertThrows(AnirufException.class, () -> legacy.startField(request));
        var field = vision.startField(request);
        var limits = new VisionSliceParam(1, 0);
        var other = new AnirufRef(self.entity());
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self));
             var rebound = new AnirufQueryQueue(() -> Optional.of(other))) {
            var initial = queue.submit(ignored -> frame -> QueryStep.ready(
                    field.read(frame, limits, () -> true).orElseThrow()), request);
            queue.tick(1);
            var old = queue.submit(legacy, request);
            queue.tick(2);
            assertEquals(eye, old.join().getObservation().eye());
            var check = rebound.submit(ignored -> frame -> {
                assertThrows(AnirufException.class, () -> field.read(frame, limits, () -> true));
                return QueryStep.ready(initial.join());
            }, request);
            rebound.tick(3);
            assertTrue(check.isDone());
            assertEquals(initial.join(), check.join());
            assertEquals(1, calls);
        }
    }
}
