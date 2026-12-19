package mcbot.aniruf.perception;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;
import static mcbot.aniruf.perception.survey.enums.PerceptionSection.body;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionCombat;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.server.ServerIdleWindow;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import org.junit.Test;

/** Real query queue, deterministic native grid. Each assertion on a port also checks thread ownership. */
public class SlicedSurveyTest extends ObservationFixture implements VisionRead {
    private static final int GRID = 1225;
    private final SceneReferenceResolver references = new SceneReferenceResolver();
    private final PerceptionQueries sliced = new PerceptionQueries(new PostureQuery(this::snapshotAtEye, this),
            new VisionQuery(this), this::query, entities, this, ref -> {
                if (this.slowDetails && ref.block().z() >= 4) waitPastDeadline();
                return inspect(ref);
            }, ray -> {
                assertSame(server, Thread.currentThread());
                assertEquals(this.eye, ray.getFrom());
                this.panorama++;
                return new RaycastResult(RaycastHitKind.MISS, ray.getFrom(), 0, Optional.empty(), Optional.empty());
            });
    private final PerceptionMcpController tools = new PerceptionMcpController(queue, sliced, references);
    private final List<Integer> pages = new ArrayList<>();
    private long tick, firstSample;
    private int starts, offset, panorama, idleRays, eyeX;
    private boolean idle, slowRays, slowDetails, crowded;
    private VecCoords eye;
    private float heading;

    @Test public void threatOnlyUsesEntityBudgetWithoutAnyBlockGrid() {
        var future = tools.perception(List.of(PerceptionSection.threats), 12d, null, null, null, null);
        var result = finish(future, false);
        assertEquals(0, panorama);
        assertEquals(0, offset);
        assertEquals(1, result.getThreats().getObserved().size());
        var risk = result.getThreats().getObserved().get(0).getAssessment();
        assertEquals(2d, risk.getMeleeReach(), 0);
        assertEquals(100, (int) risk.getConfidence());
        assertTrue(risk.getUrgency() > 80); // Includes the approach, not just the distance.
        assertTrue(result.getVisibleBlocks().isEmpty());
        assertTrue(result.getVisibleEntities().isEmpty());
    }

    @Test public void normalTicksFinishWithoutIdleAndMergeTheNearestFace() {
        var future = request();
        var result = finish(future, false);
        assertEquals(1, starts);
        assertEquals(GRID, offset);
        assertEquals(0, idleRays);
        assertTrue(pages.size() >= 6);
        assertEquals(24, panorama);
        assertEquals(8, result.getSurroundings().getSightDistance().size());
        assertFalse(result.getSurroundings().isTurned());
        assertEquals(1, result.getVisibleBlocks().size());
        assertEquals(5, inspections); // one merged cell and four environment reads
        var target = references.resolve(new SceneReferenceParam(
                result.getVisibleBlocks().get(0).getReferenceId(), self, tick));
        assertEquals(new VecCoords(0, 2.62, 4), target.getWorldPoint());
        assertEquals(firstSample, target.getFrame().getSampleTick().longValue());
        assertEquals(1, result.getVisibleEntities().size());
        assertEquals("minecraft:sheep", result.getVisibleEntities().get(0).getTypeKey());
        assertEquals(firstSample, result.getSenses().getSampleTick().longValue());
        assertEquals(1, result.getSenses().getPeripheral().size());
        assertEquals(1, result.getSenses().getIntuition().size());
    }

    @Test public void idleWindowStopsMidGridAndWraparoundDoesNotRestart() {
        yaw = 359f;
        var future = request();
        begin(future);
        yaw = 1f;
        queue.tick(++tick);
        offerIdle(3);
        assertTrue(idleRays <= 3);
        var result = finish(future, true);
        assertEquals(1, starts);
        assertEquals(GRID, offset);
        assertTrue(idleRays > 3);
        assertEquals(24, panorama);
        assertEquals(0, result.getSurroundings().getUnknownRays().intValue());
    }

    @Test public void fullIdleWindowsAllowTheSameGridWithMoreWorkBetweenTicks() {
        var result = finish(request(), true);
        assertEquals(1, starts);
        assertEquals(GRID, offset);
        assertTrue(idleRays > 0);
        assertEquals(24, panorama);
        assertEquals(1, result.getVisibleBlocks().size());
        assertEquals(8, result.getSurroundings().getSightDistance().size());
    }

    @Test public void skippedTicksDiscardExpiredEvidenceInsteadOfStartingAgain() {
        var future = request();
        begin(future);
        tick += SURVEY_TICKS;
        queue.tick(tick);
        assertTrue(future.isDone());
        var result = future.join();
        assertPartial(result, "SURVEY_BUDGET");
        assertEquals(1, starts);
        assertTrue(result.getVisibleBlocks().isEmpty());
        assertTrue(result.getVisibleEntities().isEmpty());
        assertNull(result.getSurroundings());
    }

    @Test public void movingDiscardsOldObservationAndBindsNewReferences() {
        var future = tools.perception(List.of(PerceptionSection.nearby, PerceptionSection.visible),
                12d, null, null, null, null);
        begin(future);
        eyeX = 3;
        var result = finish(future, true);
        assertEquals(2, starts);
        assertEquals(GRID, offset);
        assertEquals(1, result.getVisibleBlocks().size());
        var target = references.resolve(new SceneReferenceParam(
                result.getVisibleBlocks().get(0).getReferenceId(), self, tick));
        assertEquals(new BlockRef("world", new Coords(3, 2, 4)), target.getBlock());
        assertEquals(firstSample, target.getFrame().getSampleTick().longValue());
        assertEquals("minecraft:sheep", result.getVisibleEntities().get(0).getTypeKey());
    }

    @Test public void repeatedTurnsReturnOnlyCurrentBodyAndNoStaleContacts() {
        var future = tools.perception(List.of(body, PerceptionSection.visible), 12d, null, null, null, null);
        begin(future);
        yaw = 45f;
        do {
            queue.tick(++tick);
            assertTrue(tick < SURVEY_TICKS);
        } while (starts < 2);
        yaw = 90f;
        var result = finish(future, true);
        assertEquals(2, starts);
        assertEquals(90f, result.getBody().getYaw(), 0f);
        assertPartial(result, "VIEW_CHANGED");
        assertTrue(result.getVisibleBlocks().isEmpty());
        assertTrue(result.getVisibleEntities().isEmpty());
        assertNull(result.getSurroundings());
    }

    @Test public void aTurnBetweenProbeAndDeliveryInvalidatesTheCompletedBatch() {
        var param = new PerceptionParam(List.of(PerceptionSection.visible), 12d, null, null, null, null);
        var cursor = sliced.survey(references).prepare(param);
        var future = queue.submit(ignored -> new QuerySampler<PerceptionResult>() {
            int probes;
            @Override public void prefetch(QueryFrame frame) { cursor.prefetch(frame); }
            @Override public QueryStep<PerceptionResult> sample(QueryFrame frame) { return cursor.sample(frame); }
            @Override public boolean current(QueryFrame frame) {
                assertSame(server, Thread.currentThread());
                if (++probes == 2) {
                    eyeX = 3;
                    assertFalse(cursor.current(frame));
                    return false;
                }
                return cursor.current(frame);
            }
        }, param);
        var result = finish(future, true);
        assertEquals(2, starts);
        assertEquals(1, result.getVisibleBlocks().size());
        var target = references.resolve(new SceneReferenceParam(
                result.getVisibleBlocks().get(0).getReferenceId(), self, tick));
        assertEquals(3, target.getBlock().block().x());
    }

    @Test public void exhaustedTimeNeverFallsBackToAFullScan() {
        slowRays = true;
        crowded = true;
        var result = finish(request(), false);
        assertEquals(1, starts);
        assertTrue(offset > 0 && offset <= GRID_TICKS);
        assertTrue(pages.stream().allMatch(n -> n <= 1));
        assertPartial(result, "RAY_BUDGET");
        assertPartial(result, "ENTITY_RAY_BUDGET");
        assertFalse(result.getVisibleBlocks().isEmpty());
    }

    @Test public void slowInspectionsYieldIndividuallyAndDoNotLoseTheSummary() {
        slowDetails = true;
        var result = finish(request(), false);
        assertPartial(result, "DETAIL_BUDGET");
        assertEquals(GRID, offset);
        assertTrue(inspections > 4 && inspections < 4 + LANDMARK_INSPECTIONS);
        assertEquals(8, result.getSurroundings().getSightDistance().size());
    }

    @Test public void noFirstSliceStillFinishesBeforeQueueTimeout() {
        var param = new PerceptionParam(List.of(PerceptionSection.visible), 12d, null, null, null, null);
        var cursor = sliced.survey(references).prepare(param);
        var future = queue.submit(ignored -> frame -> {
            assertTrue(frame.tryAcquire(frame.remaining() - 16));
            return cursor.sample(frame);
        }, param);
        var result = finish(future, false);
        assertPartial(result, "RAY_BUDGET");
        assertEquals(0, starts);
        assertTrue(tick <= GRID_TICKS + 1);
    }

    @Test public void manyRequestsShareOneClockAndBodyOnlyNeverScans() {
        var bodyOnly = tools.perception(List.of(body), 12d, null, null, null, null);
        queue.tick(++tick);
        assertNotNull(bodyOnly.join().getBody());
        assertEquals(0, starts + panorama);
        slowRays = true;
        var first = request();
        var second = request();
        queue.tick(++tick);
        assertTrue(starts <= 1);
        first.cancel(false);
        second.cancel(false);
    }

    private CompletableFuture<PerceptionResult> request() {
        return tools.perception(List.of(PerceptionSection.visible), 12d, null, null, null, null);
    }

    private void begin(CompletableFuture<PerceptionResult> future) {
        while (starts == 0) {
            queue.tick(++tick);
            assertFalse(future.isDone());
            assertTrue(tick < GRID_TICKS);
        }
    }

    private PerceptionResult finish(CompletableFuture<PerceptionResult> future, boolean withIdle) {
        while (!future.isDone() && tick < SURVEY_TICKS + 5) {
            queue.tick(++tick);
            if (withIdle) offerIdle(Integer.MAX_VALUE);
            // The two probe stages use the real queue executor, never wait on it from the sampler.
            if (!future.isDone()) LockSupport.parkNanos(5_000_000);
        }
        assertTrue("no reply after " + tick + " ticks", future.isDone());
        var result = future.join();
        System.out.println("survey ticks=" + tick + " front=" + pages + " idle=" + idleRays
                + " panorama=" + panorama + " details+environment=" + inspections + " issues=" + result.getIssues());
        return result;
    }

    private void offerIdle(int cap) {
        int previous = idleRays;
        idle = true;
        queue.onIdle(new ServerIdleWindow() {
            @Override public long tick() { return tick; }
            @Override public boolean hasTime() { return idleRays - previous < cap; }
        });
        idle = false;
    }

    private static void assertPartial(PerceptionResult result, String reason) {
        assertTrue(result.isTruncated());
        assertTrue(result.getIssues().toString(), result.getIssues().contains(new PerceptionResult.Issue("visible", reason)));
    }

    private static void waitPastDeadline() {
        long start = System.nanoTime();
        while (System.nanoTime() - start < SCAN_NANOS) LockSupport.parkNanos(SCAN_NANOS);
    }

    private EntitySnapshot snapshotAtEye(EntityRef ref) {
        var current = entities.read(ref);
        var view = new EntityView(yaw, 0f, VecCoords.of(eyeX, 2.6, 0), Optional.empty(), Optional.empty());
        return new EntitySnapshot(ref, true, current.placement(), current.identity(), current.kinematics(),
                Optional.of(view), current.vitals());
    }

    @Override public boolean supportsBlockRaySlices() { return true; }

    @Override public VisionQueryResult query(VisionQueryParam param) {
        assertSame(server, Thread.currentThread());
        var slice = param.getBlockRaySlice();
        if (slice == null) {
            assertEquals(Integer.valueOf(0), param.getMaxBlockHits());
            assertNotNull(param.getEntityRayBudget());
            assertTrue(param.getEntityRayBudget().tryAcquire());
            assertNotNull(param.getMargin());
            var point = VecCoords.of(3, 2.6, 0);
            var view = new VisionQueryResult(VecCoords.of(0, 2.6, 0), yaw, 0f, Optional.empty(),
                    List.of(new VisionEntityHit(seen, 3d, point, true)));
            var details = new VisionContact(seen, point, false, false, true);
            var combat = new VisionCombat();
            combat.setMeleeReach(2d);
            combat.setMeleeDistance(3d);
            combat.setAttackDamage(5d);
            details.setCombat(combat);
            details.setTargetingObserver(true);
            details.setVelocity(VecCoords.of(-.5, 0, 0));
            view.supplement().setContacts(List.of(details));
            view.supplement().setObserverVelocity(VecCoords.of(0, 0, 0));
            view.supplement().setObserverDefense(new VisionCombat.Defense(20d, 20d, 0d, 0d, 0, false, false, false));
            return view;
        }
        boolean initial = param.getEyeOverride() == null;
        if (initial) {
            starts++;
            offset = 0;
            firstSample = tick;
            eye = VecCoords.of(eyeX, 2.62, 0);
            heading = yaw;
            assertEquals(ENTITY_LIMIT, param.getMaxHits());
            var budget = param.getEntityRayBudget();
            assertNotNull(budget);
            if (crowded) {
                while (budget.tryAcquire()) {}
                assertTrue(budget.getUsed() <= ENTITY_RAYS);
            } else {
                budget.tryAcquire();
            }
        } else {
            assertEquals(0, param.getMaxHits());
            assertNull(param.getEntityRayBudget());
            assertEquals(eye, param.getEyeOverride());
            assertEquals(heading, param.getYawOverride(), 0f);
        }
        assertEquals(offset, slice.getNextOffset());
        int previous = offset;
        while (offset < GRID && slice.tryAcquire()) {
            offset++;
            if (idle) idleRays++;
            if (slowRays) waitPastDeadline();
        }
        slice.finish(offset, offset == GRID);
        assertTrue(slice.getUsed() <= FRONT_RAYS);
        pages.add(offset - previous);
        var hits = new ArrayList<VisionBlockHit>();
        for (int i = 0; i < Math.min(slowDetails ? LANDMARK_INSPECTIONS : 1, slice.getUsed()); i++) {
            var block = new BlockRef("world", new Coords(eyeX, 2 + i / 10, 4 + i % 10));
            landmarkTypes.put(block, "minecraft:stone");
            var point = new VecCoords(eyeX + (previous < 512 ? .8 : 0), 2.62 + i / 10, 4 + i % 10);
            hits.add(new VisionBlockHit(block, Math.hypot(point.x() - eyeX, point.z()),
                    Map.of(InteractBlockFace.NORTH, point)));
        }
        var result = new VisionQueryResult(eye, heading, 0f, Optional.empty(),
                initial ? List.of(new VisionEntityHit(seen, 1d, positions.get(seen))) : List.of(), hits);
        if (initial && !crowded) {
            assertNotNull(param.getMargin());
            var center = new VisionContact(seen, positions.get(seen), false, false, true);
            center.setType("minecraft:sheep");
            result.supplement().setContacts(List.of(center,
                    new VisionContact(ref(10), VecCoords.of(eyeX + 7, 2.6, 2.5), false, true, false),
                    new VisionContact(ref(11), VecCoords.of(eyeX, 2.6, -3), true, false, false)));
        }
        return result;
    }
}
