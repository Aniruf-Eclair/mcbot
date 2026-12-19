package mcbot.attention.focus;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.EntityView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleBlockView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleEntityView;
import mcbot.attention.append.domain.AttentionResult;
import mcbot.common.basic.BasicResult;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import org.junit.Test;

public class AttentionProjectionTest {
    private final AttentionFocus focus = new AttentionFocus();
    private AnirufRef self = new AnirufRef(ref(1));
    private AttentionResult note;

    @InfoMethod(OBSERVATION) private void look() {}
    @InfoMethod(INTENTION) private void select(@InfoParam({TARGET, REFERENCE}) String id) {}
    @InfoMethod(STATE) private void inspect(@InfoParam({TARGET, REFERENCE}) String id) {}
    private void other() {}

    private static EntityRef ref(int id) {
        return new EntityRef(new UUID(4, id), "test");
    }

    private static VisibleEntityView hit(int id, long sample, Boolean threat) {
        return new VisibleEntityView("test:mob", (double) id, RelativeDirection.AHEAD, Visibility.VISIBLE,
                "token-" + id + "-" + sample, new VisionEntityHit(ref(id), id, VecCoords.of(id, 64, 0), threat), null);
    }

    private static VisibleBlockView block(int x, long tick, String type) {
        return new VisibleBlockView(type, (double) x, RelativeDirection.RIGHT, "cell-" + x + "-" + tick,
                new BlockRef("test", new Coords(x, 64, 0)));
    }

    private static EntityView near(int id, long tick, double distance) {
        return new EntityView("test:mob", distance, RelativeDirection.AHEAD, "near-" + id + "-" + tick,
                new EntityLocation(ref(id), VecCoords.of(distance, 64, 0), distance));
    }

    private PerceptionResult sample(long tick, List<EntityView> near, List<VisibleEntityView> rows, List<VisibleBlockView> cells) {
        return new PerceptionResult(null, List.of(), false, null, near, rows, cells, null, self,
                near.isEmpty() ? null : tick, near.isEmpty() ? null : VecCoords.of(0, 64, 0), tick);
    }

    private PerceptionResult view(long tick, VisibleEntityView... rows) {
        return sample(tick, List.of(), List.of(rows), List.of());
    }

    private Map<Field, List<Integer>> project(Method method, Object value, String id) {
        var notes = new ArrayList<ResultAppend>();
        var order = focus.project(method, ignored -> id, value, notes::add);
        assertTrue(notes.size() <= 1);
        note = notes.isEmpty() ? null : (AttentionResult) notes.get(0).getResult();
        return order;
    }

    private Map<Field, List<Integer>> see(PerceptionResult value) throws Exception {
        return project(getClass().getDeclaredMethod("look"), value, null);
    }

    private static Field field(String name) throws Exception {
        return PerceptionResult.class.getDeclaredField(name);
    }

    @Test public void vigilanceAloneOnlyChangesOrder() throws Exception {
        var remembered = hit(3, 1, false);
        remembered.setVigilance(22);
        var order = see(view(1, hit(2, 1, false), remembered));
        assertEquals(List.of(1, 0), order.get(field("visibleEntities")));
        assertNull(note);
    }

    @Test public void vigilanceBreaksTiesButNeverCreatesAThreatAndProtectsTheRow() throws Exception {
        for (int i = 1; i <= 4; i++) {
            var watching = hit(3, i, false);
            watching.setVigilance(40);
            var oriented = hit(4, i, false);
            oriented.setLook(mcbot.common.spatial.LookOrientation.fromAngles(35, 15));
            var current = view(i, hit(2, i, false), watching, oriented, hit(5, i, true));
            assertEquals(List.of(3, 1, 0, 2), see(current).get(field("visibleEntities")));
            assertEquals(List.of(1), note.getVisionEntities().getThreat());
            assertNull(note.getVisionEntities().getHiddenRepeats());
        }
    }

    @Test public void filtersOnlyAfterThreeDistinctTicksAndRefreshesOnSixthWithoutTouchingSource() throws Exception {
        var filtered = Map.of(field("visibleEntities"), List.of(0, 1));
        for (int i : new int[]{1, 2, 2, 1, 3, 3, 4, 5, 6, 7}) {
            var view = view(i, hit(2, i, false), hit(3, i, false), hit(4, i, null));
            var order = see(view);
            assertEquals(3, view.getVisibleEntities().size());
            if (i < 3 || i == 6) {
                assertTrue(order.isEmpty());
                assertNull(note);
            } else {
                assertEquals(filtered, order);
                assertEquals(Integer.valueOf(1), note.getVisionEntities().getHiddenRepeats());
            }
        }
        assertTrue(see(view(8, hit(2, 8, false))).isEmpty());
        assertNull(note);
        assertTrue(see(view(9, hit(2, 9, false), hit(3, 9, false))).isEmpty());
        assertNull(note);
        see(view(10, hit(2, 10, false), hit(3, 10, false)));
        assertEquals(Map.of(field("visibleEntities"), List.of(0)), see(view(11, hit(2, 11, false), hit(3, 11, false))));
        var changed = new VisibleEntityView("test:mob", 3., RelativeDirection.RIGHT, Visibility.VISIBLE,
                "turned", new VisionEntityHit(ref(3), 3., VecCoords.of(3, 64, 0), false), null);
        assertTrue(see(view(12, hit(2, 12, false), changed)).isEmpty());
        assertNull(note);
        self = new AnirufRef(ref(1));
        assertTrue(see(view(13, hit(2, 13, false), hit(3, 13, false))).isEmpty());
        assertNull(note);
        see(view(14, hit(2, 14, false), hit(3, 14, false)));
        assertTrue(see(view(215, hit(2, 15, false), hit(3, 15, false))).isEmpty());
        assertNull(note);
    }

    @Test public void retainsConfirmedThreatsMissesAndNewHitsWithFinalPositions() throws Exception {
        for (int i = 1; i <= 2; i++) see(view(i, hit(2, i, false), hit(3, i, false), hit(4, i, false)));
        var miss = new VisibleEntityView(null, 1., null, Visibility.NOT_OBSERVED, "unconfirmed", null, null, null, null,
                null, null, null, null);
        var current = view(3, hit(2, 3, false), miss, hit(3, 3, false), hit(4, 3, true), hit(5, 3, false));
        assertEquals(Map.of(field("visibleEntities"), List.of(3, 1, 4, 0)), see(current));
        var observed = note.getVisionEntities();
        assertEquals(List.of(1), observed.getThreat());
        assertEquals(List.of(3), observed.getFirstSeen());
        assertEquals(Integer.valueOf(1), observed.getHiddenRepeats());
        assertEquals(5, current.getVisibleEntities().size());
        assertFalse(current.isTruncated());
    }

    @Test public void nearbyVisionAndBlocksCountSeparatelyAndRetainMovingAndChangedRows() throws Exception {
        for (int i = 1; i <= 4; i++) {
            var order = see(sample(i, List.of(near(2, i, 2), near(3, i, i == 4 ? 4 : 5), near(4, i, 6)),
                    List.of(hit(2, i, false), hit(3, i, false), hit(4, i, false)),
                    List.of(block(6, i, "test:stone"), block(7, i, i == 4 ? "test:stone" : "test:ore"),
                            block(8, i, "test:stone"))));
            if (i < 3) {
                assertTrue(order.isEmpty());
                assertNull(note);
                continue;
            }
            // Even after the middle row becomes urgent it cannot replace the ordinary representative.
            var expected = i == 3 ? List.of(0, 1) : List.of(1, 0);
            assertEquals(Map.of(field("visibleEntities"), expected, field("visibleBlocks"), expected,
                    field("nearby"), expected), order);
            assertEquals(Integer.valueOf(1), note.getProximity().getHiddenRepeats());
            assertEquals(Integer.valueOf(1), note.getVisionEntities().getHiddenRepeats());
            assertEquals(Integer.valueOf(1), note.getVisionBlocks().getHiddenRepeats());
        }
        assertEquals(List.of(1), note.getProximity().getApproach());
        assertNull(note.getVisionEntities().getApproach());
        assertEquals(List.of(1), note.getVisionBlocks().getBlockChange());
        var nearOnly = new PerceptionResult(null, List.of(), false, null, List.of(near(2, 5, 2), near(3, 5, 3)),
                List.of(), List.of(), null, self, 5L, VecCoords.of(0, 64, 0), null);
        assertEquals(Map.of(field("nearby"), List.of(1, 0)), see(nearOnly));
        assertEquals(List.of(1), note.getProximity().getApproach());
        assertNull(note.getProximity().getHiddenRepeats());
    }

    @Test public void keepsRareCellsAndAtLeastHalfEvenWhenNearlyEverythingIsIdentical() throws Exception {
        for (int i = 1; i <= 6; ++i) {
            var cells = new ArrayList<VisibleBlockView>();
            for (int j = 1; j <= 7; ++j) cells.add(block(j, i, "test:stone"));
            cells.add(block(8, i, "test:ore"));
            var order = see(sample(i, List.of(), List.of(), cells));
            if (i < 3 || i == 6) {
                assertTrue(order.isEmpty());
                assertNull(note);
            } else {
                assertEquals(Map.of(field("visibleBlocks"), List.of(0, 1, 2, 7)), order);
                assertEquals(Integer.valueOf(4), note.getVisionBlocks().getHiddenRepeats());
            }
        }
    }

    @Test public void directionsAndReferenceAvailabilityEachKeepAnOrdinaryRepresentative() throws Exception {
        for (int i = 1; i <= 3; ++i) {
            var cells = new ArrayList<VisibleBlockView>();
            for (int j = 0; j < 6; ++j) {
                var direction = j == 5 ? RelativeDirection.LEFT : RelativeDirection.RIGHT;
                cells.add(new VisibleBlockView("test:stone", j + 1., direction, j == 4 ? "id-" + i : null,
                        new BlockRef("test", new Coords(j, 65, 0))));
            }
            var order = see(sample(i, List.of(), List.of(), cells));
            if (i < 3) assertTrue(order.isEmpty());
            else {
                assertEquals(Map.of(field("visibleBlocks"), List.of(0, 4, 5)), order);
                assertEquals(Integer.valueOf(3), note.getVisionBlocks().getHiddenRepeats());
            }
        }
    }

    @Test public void aNewIndividualOfAnExistingTypeIsKeptAlongsideItsOrdinaryRepresentative() throws Exception {
        for (int i = 1; i <= 2; ++i) see(view(i, hit(2, i, false), hit(3, i, false), hit(4, i, false)));
        assertEquals(Map.of(field("visibleEntities"), List.of(3, 0)), see(view(3, hit(2, 3, false),
                hit(3, 3, false), hit(4, 3, false), hit(5, 3, false))));
        assertEquals(List.of(1), note.getVisionEntities().getFirstSeen());
        assertEquals(Integer.valueOf(2), note.getVisionEntities().getHiddenRepeats());
    }

    private final class Done implements BasicResult {
        @InfoParam(RESULT) boolean success = true;
        @InfoEntity(SELF) @InfoParam({SUBJECT, REFERENCE}) private transient AnirufRef actor = self;
        @InfoEntity(SELF) @InfoParam(value = {CURRENT, SAMPLE_TICK}, unit = InfoUnit.TICK)
        private transient Long clock;
        Done(Long tick) { clock = tick; }
    }

    private AttentionResult action(String method, Object result, String input) throws Exception {
        Method tool = method.equals("other") ? getClass().getDeclaredMethod(method)
                : getClass().getDeclaredMethod(method, String.class);
        assertTrue(project(tool, result, input).isEmpty());
        return note;
    }

    @Test public void targetFollowsIdentityAcrossTokensAndProtectsAnOtherwiseRedundantRow() throws Exception {
        for (int i = 1; i <= 3; i++) see(view(i, hit(2, i, false), hit(3, i, false)));
        var prior = action("select", new Done(9L), "token-3-1").getPreviousObservation();
        assertEquals("target", prior.getSubject());
        assertEquals(Long.valueOf(6), prior.getAgeTicks());
        assertEquals(Double.valueOf(3), prior.getDistance());
        assertEquals("test:mob", prior.getType());
        assertEquals("AHEAD", prior.getDirection());
        assertNull(prior.getWasThreat());
        assertNull(action("select", new Done(10L), "token-3-2"));
        assertNull(action("other", new Done(11L), null));
        assertEquals(Map.of(field("visibleEntities"), List.of(1, 0)), see(view(12, hit(2, 12, false), hit(3, 12, false))));
        assertNull(note.getVisionEntities().getHiddenRepeats());
        assertEquals(List.of(1), note.getVisionEntities().getIntent());
    }

    private PerceptionResult nearbyOnly(long tick, double distance) {
        return new PerceptionResult(null, List.of(), false, null, List.of(near(3, tick, distance)),
                List.of(), List.of(), null, self, tick, VecCoords.of(0, 64, 0), null);
    }

    @Test public void aProximityReferenceCanRecallItsTargetWithoutAnyVisualEvidence() throws Exception {
        see(nearbyOnly(10, 4));
        assertNull(action("other", new Done(12L), null));
        var target = action("select", new Done(16L), "near-3-10").getPreviousObservation();
        assertEquals("target", target.getSubject());
        assertEquals("proximity", target.getChannel());
        assertEquals(Long.valueOf(6), target.getAgeTicks());
        assertEquals("test:mob", target.getType());
        assertEquals("AHEAD", target.getDirection());
        assertEquals(Double.valueOf(4), target.getDistance());
        assertNull(target.getWasThreat());
        assertNull(action("select", new Done(17L), "near-3-10"));
    }

    @Test public void latestSampleWinsWithVisualTieBreakAndOnlyVisualSamplesCanDateThreats() throws Exception {
        see(sample(10, List.of(near(3, 10, 5)), List.of(hit(3, 10, true)), List.of()));
        var same = action("inspect", new Done(11L), "near-3-10").getPreviousObservation();
        assertEquals("vision_entity", same.getChannel());
        assertEquals(Double.valueOf(3), same.getDistance());
        assertEquals(Boolean.TRUE, same.getWasThreat());
        see(nearbyOnly(15, 6));
        var updated = action("inspect", new Done(16L), "token-3-10").getPreviousObservation();
        assertEquals("proximity", updated.getChannel());
        assertEquals(Long.valueOf(1), updated.getAgeTicks());
        assertEquals(Double.valueOf(6), updated.getDistance());
        assertNull(updated.getWasThreat());
        var earlier = action("other", new Done(17L), null).getPreviousObservation();
        assertEquals("vision_entity", earlier.getChannel());
        assertEquals(Long.valueOf(7), earlier.getAgeTicks());
        assertEquals(Double.valueOf(3), earlier.getDistance());
        assertEquals(Boolean.TRUE, earlier.getWasThreat());
        see(view(10, hit(3, 10, true)));
        assertNull(action("other", new Done(18L), null));
    }

    @Test public void deferredVisualReadCannotReplaceNewerProximityOrBorrowItsFreshness() throws Exception {
        var delayed = new PerceptionResult(null, List.of(), false, null, List.of(near(3, 205, 5)),
                List.of(hit(3, 10, true)), List.of(), null, self, 205L, VecCoords.of(0, 64, 0), 10L);
        see(delayed);
        assertNull(action("other", new Done(211L), null));
        var current = action("inspect", new Done(212L), "near-3-205").getPreviousObservation();
        assertEquals("proximity", current.getChannel());
        assertEquals(Long.valueOf(7), current.getAgeTicks());
        assertNull(current.getWasThreat());
        see(sample(213, List.of(near(3, 213, 4)), List.of(), List.of()));
        assertNull(action("other", new Done(214L), null));
    }

    @Test public void crossToolRecallIsBoundDatedAndDeduplicatedByRole() throws Exception {
        see(view(10, hit(2, 10, false), hit(3, 10, true)));
        assertNull(action("other", new Done(9L), null));
        assertNull(action("other", new Done(null), null));
        var failed = new Done(12L);
        failed.success = false;
        assertNull(action("other", failed, null));
        var rebound = new Done(12L);
        rebound.actor = new AnirufRef(ref(1));
        assertNull(action("other", rebound, null));
        assertNull(action("inspect", new Done(12L), "unknown"));
        var threat = action("other", new Done(12L), null).getPreviousObservation();
        assertEquals("threat", threat.getSubject());
        assertEquals(Boolean.TRUE, threat.getWasThreat());
        assertEquals(Long.valueOf(2), threat.getAgeTicks());
        assertNull(action("other", new Done(13L), null));
        assertNull(action("inspect", new Done(11L), "token-3-10"));
        assertEquals("target", action("inspect", new Done(13L), "token-3-10").getPreviousObservation().getSubject());
        assertNull(action("inspect", new Done(14L), "token-3-10"));
        see(view(15, hit(3, 15, null)));
        assertNull(action("other", new Done(16L), null));
        assertNull(action("inspect", new Done(16L), "token-3-15").getPreviousObservation().getWasThreat());
        see(view(17, hit(3, 17, true)));
        see(view(18, hit(2, 18, false)));
        assertNull(action("other", new Done(19L), null));
        assertNull(action("inspect", new Done(218L), "token-3-17"));
        see(view(219, hit(3, 19, true)));
        assertNull(action("other", new Done(420L), null));
    }

    private final class Unsorted implements BasicResult {
        @InfoEntity(SELF) @InfoParam({SUBJECT, REFERENCE}) private transient AnirufRef actor = self;
        @InfoEntity(VISION) @InfoParam(value = {CURRENT, SAMPLE_TICK}, unit = InfoUnit.TICK)
        private transient Long clock = 30L;
        @InfoEntity({VISION, ENTITY}) @InfoParam({EVIDENCE, VISIBILITY})
        List<?> changes = List.of(hit(2, 30, false), hit(3, 30, true));
    }

    @Test public void trustedViewCanRankAndFilterByTagsWithoutDisplayPermissionFlagsOrMethodAnnotation() throws Exception {
        var sample = new Unsorted();
        var look = getClass().getDeclaredMethod("look");
        assertTrue(focus.order(look, null, sample).isEmpty());
        var other = getClass().getDeclaredMethod("other");
        assertEquals(Map.of(Unsorted.class.getDeclaredField("changes"), List.of(1, 0)), project(other, sample, null));
        assertEquals(List.of(1), note.getVisionEntities().getThreat());
        for (int i = 31; i < 36; i++) {
            sample.clock = (long) i;
            sample.changes = List.of(hit(2, i, false), hit(3, i, false));
            var order = project(other, sample, null);
            // Tick 35 is the sixth sample for the first subject. The other still needs a representative.
            if (i < 33 || i == 35) {
                assertTrue(order.isEmpty());
                assertNull(note);
            } else {
                assertEquals(Map.of(Unsorted.class.getDeclaredField("changes"), List.of(0)), order);
                assertEquals(Integer.valueOf(1), note.getVisionEntities().getHiddenRepeats());
            }
            assertTrue(focus.order(look, null, sample).isEmpty());
        }
        assertNull(action("other", new Done(36L), null));
    }

    private static final class ExtraState {
        @InfoParam(TYPE) String type = "test:mob";
        @InfoParam(DIRECTION) RelativeDirection dir = RelativeDirection.AHEAD;
        @InfoParam(DISTANCE) Double distance = 5.;
        @InfoParam(RESULT) String outcome = "additional execution evidence";
        @InfoEntity({ENTITY, OBSERVATION, VISION}) @InfoParam({VISIBILITY, EVIDENCE})
        private transient VisionEntityHit raw;
        ExtraState(int id) {
            raw = new VisionEntityHit(ref(id), 5., VecCoords.of(5, 64, 0), false);
        }
    }

    @Test public void aRowWithAdditionalOutcomeFieldsIsNeverClassifiedAsAnOrdinaryRepeat() throws Exception {
        var sample = new Unsorted();
        sample.changes = List.of(new ExtraState(2), new ExtraState(3), new ExtraState(4));
        for (int i = 0; i < 7; i++) {
            sample.clock++;
            assertTrue(project(getClass().getDeclaredMethod("other"), sample, null).isEmpty());
            assertNull(note);
        }
    }
}
