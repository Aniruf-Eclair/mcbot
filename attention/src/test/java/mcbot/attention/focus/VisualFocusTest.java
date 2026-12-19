package mcbot.attention.focus;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.EntityView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleBlockView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleEntityView;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import org.junit.Test;

public class VisualFocusTest {
    private final AttentionFocus focus = new AttentionFocus();
    private AnirufRef self = new AnirufRef(ref(1));

    @InfoMethod(OBSERVATION) private void look() {}
    @InfoMethod(INTENTION) private void choose(@InfoParam({REFERENCE, TARGET}) String id) {}

    private Map<Field, List<Integer>> see(Object result) throws Exception {
        return focus.order(getClass().getDeclaredMethod("look"), null, result);
    }

    private void select(String id) throws Exception {
        assertTrue(focus.order(getClass().getDeclaredMethod("choose", String.class), i -> id, null).isEmpty());
    }

    private static EntityRef ref(int id) {
        return new EntityRef(new UUID(1, id), "world");
    }

    private static EntityView near(int id, double x) {
        return new EntityView("same", x, null, "near-" + id, new EntityLocation(ref(id), VecCoords.of(x, 64, 0), x));
    }

    private static VisibleEntityView hit(int id, int sample, Boolean threat) {
        // Ray intersections move even for stationary targets. Type can be absent on a visual-only read.
        var point = VecCoords.of(200 - sample, 64, 0);
        return new VisibleEntityView(null, (double) id, null, Visibility.VISIBLE, "token-" + id + "-" + sample,
                new VisionEntityHit(ref(id), id, point, threat), null);
    }

    private static VisibleEntityView unseen(int id) {
        return new VisibleEntityView("same", 1., null, Visibility.NOT_OBSERVED, "unconfirmed-" + id, null, null, null,
                null, null, null, null, null);
    }

    private static VisibleBlockView cell(int x, String type, int sample) {
        return new VisibleBlockView(type, (double) sample, null, "cell-" + x + "-" + sample,
                new BlockRef("world", new Coords(x, 63, 0)));
    }

    private PerceptionResult report(Long nearTick, List<EntityView> near, long tick, List<VisibleEntityView> seen,
            List<VisibleBlockView> blocks, boolean truncated) {
        return new PerceptionResult(null, List.of(), truncated, null, near, seen, blocks, null, self,
                nearTick, nearTick == null ? null : VecCoords.of(0, 64, 0), tick);
    }

    private PerceptionResult view(long tick, VisibleEntityView... rows) {
        return report(null, List.of(), tick, List.of(rows), List.of(), false);
    }

    private static Field list(String name) throws Exception {
        return PerceptionResult.class.getDeclaredField(name);
    }

    @Test public void scoresOnlyReorderConfirmedThreatsInTheSameFrame() throws Exception {
        var ordinary = hit(2, 1, false);
        ordinary.setRisk(100);
        var low = hit(3, 1, true);
        low.setRisk(22);
        var unknown = hit(4, 1, true);
        var high = hit(5, 1, true);
        high.setRisk(44);
        var invalid = hit(6, 1, true);
        invalid.setRisk(101);
        var tied = hit(7, 1, true);
        tied.setRisk(44);
        var near = List.of(near(2, 1), near(3, 2), near(4, 3), near(5, 4), near(6, 5), near(7, 6));
        var frame = report(10L, near, 10, List.of(ordinary, low, unknown, high, invalid, tied), List.of(), false);
        var expected = List.of(3, 2, 5, 4, 1, 0);
        assertEquals(Map.of(list("visibleEntities"), expected, list("nearby"), expected), see(frame));
        assertSame(ordinary, frame.getVisibleEntities().get(0));
        assertTrue(see(view(11, hit(3, 2, true), hit(5, 2, true))).isEmpty());
    }

    @Test public void aroundCornerFirstConfirmedSightOutranksFamiliarRowsButMissesKeepTheirSlots() throws Exception {
        var near = List.of(near(2, 1), near(3, 4));
        assertTrue(see(report(101L, near, 101, List.of(hit(2, 1, null), unseen(3)), List.of(), false)).isEmpty());
        var turn = report(102L, near, 102, List.of(hit(2, 2, null), unseen(5), hit(3, 2, null)), List.of(), false);
        var order = Map.of(list("nearby"), List.of(1, 0), list("visibleEntities"), List.of(2, 1, 0));
        assertEquals(order, see(turn));
        assertEquals(order, see(turn));
        assertEquals("token-2-2", turn.getVisibleEntities().get(0).getReferenceId());
        assertEquals("near-2", turn.getNearby().get(0).getReferenceId());
        select("unconfirmed-3");
        assertTrue(see(view(103, hit(2, 3, null), hit(3, 3, null))).isEmpty());
    }

    @Test public void currentThreatBeatsChosenIndividualDiscoveryAndApproachThenSwitchesAndClears() throws Exception {
        var nearby = list("nearby");
        var visible = list("visibleEntities");
        var baseline = report(110L, List.of(near(2, 8), near(3, 10), near(4, 16)), 110,
                List.of(hit(2, 1, false), hit(3, 1, false), hit(4, 1, true)), List.of(), false);
        assertEquals(Map.of(nearby, List.of(2, 0, 1), visible, List.of(2, 0, 1)), see(baseline));
        select("token-3-1");
        var next = report(111L, List.of(near(2, 6), near(3, 10), near(4, 16), near(5, 17)), 111,
                List.of(hit(2, 2, false), hit(3, 2, null), hit(4, 2, true), hit(5, 2, false)), List.of(), false);
        assertEquals(Map.of(nearby, List.of(2, 1, 3, 0), visible, List.of(2, 1, 3, 0)), see(next));
        assertEquals(Map.of(visible, List.of(2, 1, 0)),
                see(view(112, hit(4, 3, false), hit(3, 3, null), hit(2, 3, true))));
        assertTrue(see(view(113, hit(4, 4, false), hit(3, 4, null), hit(2, 4, null))).isEmpty());
        assertEquals(Map.of(visible, List.of(0, 2, 1)),
                see(view(114, hit(2, 5, true), hit(3, 5, false), hit(6, 5, false))));
        assertTrue(see(view(115, hit(3, 6, false), hit(2, 6, false))).isEmpty());
    }

    @Test public void turningAwayAndMissingFramesDontTurnAReappearanceIntoADiscovery() throws Exception {
        var visible = list("visibleEntities");
        assertTrue(see(view(10, hit(2, 1, null), hit(3, 1, null))).isEmpty());
        assertTrue(see(report(null, List.of(), 11, List.of(unseen(3)), List.of(), true)).isEmpty());
        assertTrue(see(view(14)).isEmpty());
        assertEquals(Map.of(visible, List.of(2, 3, 0, 1)),
                see(view(20, hit(2, 2, null), hit(3, 2, null), hit(4, 2, null), hit(5, 2, null))));
        assertTrue(see(view(19, hit(3, 1, null), hit(6, 1, true))).isEmpty());
        assertEquals(Map.of(visible, List.of(1, 0)), see(view(21, hit(3, 3, null), hit(6, 3, null))));
    }

    @Test public void landmarkIdentityIgnoresFaceButDistinguishesNeighborAndCellTypeChange() throws Exception {
        var blocks = list("visibleBlocks");
        assertTrue(see(report(null, List.of(), 30, List.of(),
                List.of(cell(1, "stone", 1), cell(2, "ore", 1)), false)).isEmpty());
        assertTrue(see(report(null, List.of(), 31, List.of(), List.of(cell(1, "stone", 2)), true)).isEmpty());
        assertEquals(Map.of(blocks, List.of(2, 0, 1)), see(report(null, List.of(), 32, List.of(),
                List.of(cell(1, "stone", 3), cell(2, "ore", 3), cell(3, "ore", 3)), false)));
        assertEquals(Map.of(blocks, List.of(1, 0, 2)), see(report(null, List.of(), 33, List.of(),
                List.of(cell(1, "stone", 4), cell(2, "stone", 4), cell(3, "ore", 4)), false)));
        assertTrue(see(report(null, List.of(), 34, List.of(),
                List.of(cell(1, "stone", 5), cell(2, "stone", 5), cell(3, "ore", 5)), false)).isEmpty());
    }

    @Test public void clocksStayIndependentAndACombinedReceiptSpendsOnlyOneIntentFrame() throws Exception {
        var visible = list("visibleEntities");
        var nearby = list("nearby");
        var near = List.of(near(2, 2), near(3, 9));
        assertEquals(Map.of(visible, List.of(1, 0)), see(report(201L, near, 200,
                List.of(hit(2, 1, null), hit(3, 1, true)), List.of(), false)));
        select("token-3-1");
        var intent = Map.of(visible, List.of(1, 0), nearby, List.of(1, 0));
        for (int i = 1; i <= 2; i++) {
            var mixed = report(201L + 2 * i, near, 200 + 2 * i,
                    List.of(hit(2, 1 + i, null), hit(3, 1 + i, false)), List.of(), false);
            assertEquals(intent, see(mixed));
            assertEquals(intent, see(mixed));
        }
        assertTrue(see(report(207L, near, 206, List.of(hit(2, 4, null), hit(3, 4, null)), List.of(), false)).isEmpty());
        assertEquals(Map.of(visible, List.of(1, 0)), see(report(204L, near, 208,
                List.of(hit(2, 5, null), hit(3, 5, true)), List.of(), false)));
        assertEquals(Map.of(nearby, List.of(1, 0)), see(report(209L, List.of(near(2, 2), near(3, 6)), 205,
                List.of(hit(2, 6, null), hit(3, 6, true)), List.of(), false)));
    }

    @Test public void sameTickReadsReevaluateThreatAndBindingOrGapResetsHistory() throws Exception {
        var visible = list("visibleEntities");
        assertEquals(Map.of(visible, List.of(1, 0)), see(view(1, hit(2, 1, false), hit(3, 1, true))));
        assertTrue(see(view(1, hit(2, 1, null), hit(3, 1, null))).isEmpty());
        select("token-3-1");
        self = new AnirufRef(ref(1));
        assertTrue(see(view(2, hit(2, 2, null), hit(3, 2, null), hit(4, 2, null))).isEmpty());
        select("token-3-2");
        assertTrue(see(view(203, hit(2, 3, null), hit(3, 3, null), hit(5, 3, null))).isEmpty());
        var next = view(204, hit(2, 4, null), hit(6, 4, null));
        assertEquals(Map.of(visible, List.of(1, 0)), see(next));
        assertTrue(new AttentionFocus().order(getClass().getDeclaredMethod("look"), null, next).isEmpty());
    }

    @Test public void oneReceiptCanOrderAllThreeListsAndEqualPrioritiesKeepInputOrder() throws Exception {
        var near = List.of(near(2, 1), near(3, 3), near(4, 4));
        assertTrue(see(report(70L, near, 70, List.of(hit(2, 1, null)),
                List.of(cell(1, "stone", 1)), false)).isEmpty());
        var combined = report(71L, near, 71, List.of(hit(2, 2, null), hit(4, 2, true), hit(3, 2, true)),
                List.of(cell(1, "stone", 2), cell(2, "ore", 2)), false);
        assertEquals(Map.of(list("nearby"), List.of(1, 2, 0), list("visibleEntities"), List.of(1, 2, 0),
                list("visibleBlocks"), List.of(1, 0)), see(combined));
    }

    @Test public void independentVisualReadsStillExpireIntentWhileBehindTheNearbyClock() throws Exception {
        var near = List.of(near(2, 2), near(3, 9));
        assertTrue(see(report(100L, near, 90, List.of(hit(2, 1, null), hit(3, 1, null)), List.of(), false)).isEmpty());
        select("token-3-1");
        var expected = Map.of(list("visibleEntities"), List.of(1, 0));
        assertEquals(expected, see(view(91, hit(2, 2, null), hit(3, 2, null))));
        assertEquals(expected, see(view(92, hit(2, 3, null), hit(3, 3, null))));
        assertTrue(see(view(93, hit(2, 4, null), hit(3, 4, null))).isEmpty());
    }

    private class Envelope {
        @InfoEntity(SELF) @InfoParam({SUBJECT, REFERENCE}) AnirufRef observer = self;
        @InfoEntity(VISION) @InfoParam(value = {CURRENT, SAMPLE_TICK}, unit = InfoUnit.TICK) Long instant = 42L;
    }
    private static class Evidence {
        @InfoParam({REFERENCE, SUBJECT}) EntityRef who;
        @InfoParam({THREAT, PREVIOUS}) boolean previous = true;
        @InfoParam({CURRENT, THREAT}) Object current;
    }
    private static class Row {
        @InfoEntity({ENTITY, OBSERVATION, VISION}) @InfoParam({VISIBILITY, EVIDENCE})
        private final Evidence fact = new Evidence();
        Row(int id, Object hostility) {
            fact.who = ref(id);
            fact.current = hostility;
        }
    }
    private class Alternate extends Envelope {
        @InfoEntity({ENTITY, VISION}) @InfoParam(value = {VISIBILITY, EVIDENCE}, sortable = true)
        List<Row> evidence = List.of(new Row(2, null), new Row(3, "true"), new Row(4, true));
    }

    @Test public void onlyCurrentBooleanThreatCountsWithoutTypeReferenceIdOrRayPosition() throws Exception {
        var alternate = new Alternate();
        assertEquals(Map.of(Alternate.class.getDeclaredField("evidence"), List.of(2, 0, 1)), see(alternate));
        alternate.instant++;
        alternate.evidence.get(2).fact.current = null;
        assertTrue(see(alternate).isEmpty());
    }

    private class Locked extends Envelope {
        @InfoEntity({ENTITY, VISION}) @InfoParam({EVIDENCE, VISIBILITY})
        List<VisibleEntityView> fixed = List.of(hit(2, 2, false), hit(3, 2, true));
    }
    private class Renamed extends Envelope {
        @InfoEntity({ENTITY, VISION}) @InfoParam(value = {VISIBILITY, EVIDENCE}, sortable = true)
        List<VisibleEntityView> observations = List.of(hit(2, 2, false), hit(3, 2, false));
    }
    private class Ambiguous extends Renamed {
        @InfoEntity({ENTITY, VISION}) @InfoParam(value = {EVIDENCE, VISIBILITY}, sortable = true)
        List<VisibleEntityView> duplicate = observations;
    }
    @InfoEntity(PREDICTION) private class Predicted extends Renamed {}
    @InfoEntity(MEMORY) private class Old extends Renamed {}
    private class WrongClock extends Envelope {
        @InfoEntity(VISION) @InfoParam(value = {CURRENT, SAMPLE_TICK}, unit = InfoUnit.TICK)
        Long second = 90L;
        @InfoEntity({ENTITY, VISION}) @InfoParam(value = {EVIDENCE, VISIBILITY}, sortable = true)
        List<VisibleEntityView> items = List.of(hit(2, 1, null), hit(3, 1, true));
    }

    @Test public void renamedTagsWorkWhileAmbiguousAndUntrustedSamplesCannotSeedSightings() throws Exception {
        assertTrue(see(view(40, hit(2, 1, null))).isEmpty());
        var missing = new Renamed();
        missing.instant = null;
        var oversize = new Renamed();
        oversize.observations = Collections.nCopies(33, hit(3, 2, true));
        var duplicate = new Renamed();
        duplicate.observations = List.of(hit(3, 1, true), hit(3, 2, true));
        var wrongWorld = new Renamed();
        var alien = new EntityRef(ref(3).uuid(), "other");
        wrongWorld.observations = List.of(hit(2, 2, false), new VisibleEntityView(null, 2., null, Visibility.VISIBLE,
                "untrusted", new VisionEntityHit(alien, 2., VecCoords.of(1, 2, 3), true), null));
        for (var invalid : List.of(new Locked(), new Predicted(), new Old(), new WrongClock(), new Ambiguous(),
                missing, oversize, duplicate, wrongWorld)) {
            assertTrue(see(invalid).isEmpty());
        }
        assertEquals(Map.of(Renamed.class.getDeclaredField("observations"), List.of(1, 0)), see(new Renamed()));
    }
}
