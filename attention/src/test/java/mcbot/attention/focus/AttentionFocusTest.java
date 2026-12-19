package mcbot.attention.focus;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class AttentionFocusTest {
    private final AttentionFocus focus = new AttentionFocus();
    private AnirufRef self = new AnirufRef(ref(1));

    @InfoMethod(OBSERVATION) private void look() {}
    @InfoMethod(INTENTION) private void choose(String ignored, @InfoParam({REFERENCE, TARGET}) String id) {}
    @InfoMethod({PREDICTION, OBSERVATION}) private void forecast() {}
    @InfoMethod(INTENTION) private void ambiguous(@InfoParam({REFERENCE, TARGET}) String a,
                                                  @InfoParam({REFERENCE, TARGET}) String b) {}

    private static Method call(String method, Class<?>... parameters) throws Exception {
        return AttentionFocusTest.class.getDeclaredMethod(method, parameters);
    }

    private static EntityRef ref(int id) {
        return new EntityRef(new UUID(0, id), "world");
    }

    private static VecCoords at(double x) {
        return VecCoords.of(x, 64, 0);
    }

    private static PerceptionResult.EntityView row(int id, long tick, double x, double origin) {
        var location = new EntityLocation(ref(id), at(x), Math.abs(x - origin));
        return new PerceptionResult.EntityView("same", location.getDistance(), null, "opaque-" + id + "-" + tick,
                location);
    }

    private PerceptionResult view(long tick, double origin, double x) {
        return new PerceptionResult(null, List.of(), false, null,
                List.of(row(2, tick, 1, origin), row(3, tick, x, origin)), List.of(), List.of(), null, self, tick, at(origin), null);
    }

    private void observe(long tick, double origin, double x, boolean reordered) throws Exception {
        var input = view(tick, origin, x);
        var result = focus.order(call("look"), i -> failInput(), input);
        var list = PerceptionResult.class.getDeclaredField("nearby");
        assertEquals(reordered ? Map.of(list, List.of(1, 0)) : Map.of(), result);
        assertEquals("opaque-2-" + tick, input.getNearby().get(0).getReferenceId());
    }

    private static String failInput() {
        throw new AssertionError("Unexpected argument access");
    }

    private void select(String id) throws Exception {
        var method = call("choose", String.class, String.class);
        assertTrue(focus.order(method, i -> i == 1 ? id : failInput(), null).isEmpty());
    }

    @Test public void habituationUsesVelocityAndResetsOnChangeOrPause() throws Exception {
        observe(10, 0, 12, false);
        observe(12, 0, 11, true);
        observe(12, 0, 11, true);
        observe(11, 0, 5, false);
        observe(16, 0, 9, true);
        observe(18, 0, 8, false);
        observe(20, 0, 6, true);
        observe(22, 0, 6, false);
        observe(24, 0, 4, true);
        observe(300, 0, 3, false);
    }

    @Test public void observerMotionAloneOrRoundingNoiseDoesNotPromoteAStillTarget() throws Exception {
        observe(10, -4, 8, false);
        observe(11, -1, 8, false);
        observe(12, 0, 7.8, false);
        observe(13, -3, 6, false); // Target moved toward us but total distance increased.
        observe(14, -2, 5, true);  // Both endpoints contributed.
    }

    @Test public void intentFollowsIdentityThroughNewReferencesForOnlyTwoFrames() throws Exception {
        observe(10, 0, 8, false);
        select("opaque-3-10");
        observe(11, 0, 8, true);
        observe(11, 0, 8, true);
        observe(12, 0, 8, true);
        observe(12, 0, 8, true);
        observe(13, 0, 8, false);
        select("unknown");
        focus.order(call("ambiguous", String.class, String.class), i -> failInput(), null);
        observe(14, 0, 8, false);
        select("opaque-3-14");
        self = new AnirufRef(ref(1));
        observe(15, 0, 5, false);
        select("opaque-3-14");
        observe(16, 0, 5, false);
        select("opaque-3-16");
        observe(300, 0, 4, false);
        var isolated = new AttentionFocus();
        assertTrue(isolated.order(call("look"), null, view(310, 0, 2)).isEmpty());
    }

    @Test public void aSelectedIndividualOutranksAnotherIndividualApproachingAtTheSameTime() throws Exception {
        observe(5, 0, 8, false);
        select("opaque-3-5");
        var second = new PerceptionResult(null, List.of(), false, null,
                List.of(row(2, 6, 0, 0), row(3, 6, 8, 0)), List.of(), List.of(), null, self, 6L, at(0), null);
        assertEquals(Map.of(PerceptionResult.class.getDeclaredField("nearby"), List.of(1, 0)),
                focus.order(call("look"), null, second));
    }

    private static class Sample {
        @InfoEntity(SELF) @InfoParam({REFERENCE, SUBJECT}) AnirufRef owner;
        @InfoParam(SAMPLE_TICK) long when;
        @InfoEntity(SELF) @InfoParam(value = {ENTITY_ORIGIN, POSITION}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
        VecCoords source = at(0);
    }

    private static class Row {
        @InfoParam(REFERENCE) String token;
        @InfoParam({EVIDENCE, POSITION}) EntityLocation anchor;
    }
    @InfoEntity(EXPECTATION) private static class Estimate extends Row {}
    private static class Bundle extends Sample {
        @InfoEntity(ENTITY) @InfoParam(value = EVIDENCE, sortable = true) List<Row> things;
    }
    private static class Predicted extends Sample {
        @InfoEntity({ENTITY, PREDICTION}) @InfoParam(value = EVIDENCE, sortable = true) List<Row> guesses;
    }
    private static class Locked extends Sample {
        @InfoEntity(ENTITY) @InfoParam(EVIDENCE) List<Row> fixed;
    }
    private static class Ambiguous extends Bundle {
        @InfoEntity(ENTITY) @InfoParam(value = EVIDENCE, sortable = true) List<Row> extra;
    }

    private <T extends Sample> T setup(T sample, long tick) {
        sample.owner = self;
        sample.when = tick;
        return sample;
    }

    private static Row point(Row row, int id, double x) {
        row.token = "r" + id;
        row.anchor = new EntityLocation(ref(id), at(x), x);
        return row;
    }

    @Test public void renamedFieldsWorkAndUntrustedFramesNeverAdvanceHistory() throws Exception {
        var method = call("look");
        var ordinary = setup(new Bundle(), 10);
        ordinary.things = List.of(point(new Row(), 2, 1), point(new Row(), 3, 9));
        assertTrue(focus.order(method, null, ordinary).isEmpty());

        var later = setup(new Bundle(), 20);
        later.things = List.of(point(new Row(), 2, 1), point(new Row(), 3, 6), point(new Row(), 4, 2));
        var forecast = setup(new Predicted(), 20);
        forecast.guesses = later.things;
        var fixed = setup(new Locked(), 20);
        fixed.fixed = later.things;
        var two = setup(new Ambiguous(), 20);
        two.extra = two.things = later.things;
        var estimated = setup(new Bundle(), 20);
        estimated.things = List.of(point(new Row(), 2, 1), point(new Estimate(), 3, 3));
        var duplicate = setup(new Bundle(), 20);
        duplicate.things = List.of(later.things.get(1), later.things.get(1));
        var absent = setup(new Bundle(), 20);
        absent.things = List.of(new Row());
        var oversized = setup(new Bundle(), 20);
        oversized.things = java.util.Collections.nCopies(33, new Row());
        for (var ignored : List.of(forecast, fixed, two, estimated, duplicate, absent, oversized)) {
            assertTrue(focus.order(method, null, ignored).isEmpty());
        }
        assertTrue(focus.order(call("forecast"), null, later).isEmpty());
        assertEquals(Map.of(Bundle.class.getDeclaredField("things"), List.of(1, 0, 2)), focus.order(method, null, later));
    }
}
