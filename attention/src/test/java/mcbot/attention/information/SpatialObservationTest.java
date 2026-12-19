package mcbot.attention.information;

import static mcbot.common.information.enums.InfoFrame.WORLD;
import static mcbot.common.information.enums.InfoUnit.*;
import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class SpatialObservationTest {
    private static final class Ref {
        @InfoParam(IDENTITY) UUID id = new UUID(0, 1);
        @InfoParam(DIMENSION) String dimension = "world";
    }

    private static class Motion {
        @InfoParam(value = {POSITION, ENTITY_ORIGIN}, frame = WORLD, unit = BLOCK)
        VecCoords point = new VecCoords(0.125, 64, 0);
        @InfoParam(value = {BLOCK_CELL, POSITION}, frame = WORLD, unit = BLOCK)
        Coords cell = new Coords(0, 64, 0);
        @InfoParam(value = {CURRENT, VELOCITY}, frame = WORLD, unit = BLOCK_PER_TICK)
        Vec3d movement = Vec3d.of(0.125, 0, 0);
    }

    private static class Angles {
        @InfoParam(value = {ORIENTATION, YAW}, frame = WORLD, unit = DEGREE)
        double first = 179;
        @InfoParam(value = {PITCH, ORIENTATION}, frame = WORLD, unit = DEGREE)
        double second = -90;
    }

    private final InformationStore store = new InformationStore();
    private final Ref ref = new Ref();

    private InformationKey key(ParamTag attribute, ParamTag role) {
        return new InformationKey(ref.dimension, ref.id, attribute, role);
    }

    private ObservationParam sample(long tick, long id, String source, Object result) {
        return new ObservationParam(tick, id, source, Set.of(MethodTag.OBSERVATION), ref, result);
    }

    @Test public void measuresDisplacementAndVelocityChangeWithoutRoundingOrRecountingProjections() {
        var raw = new Motion();
        var origin = key(POSITION, ENTITY_ORIGIN);
        var block = key(POSITION, BLOCK_CELL);
        var speed = key(VELOCITY, CURRENT);
        var first = store.merge(sample(3, 1, "raw", raw));
        assertTrue(first.isAccepted());
        assertTrue(first.getValues().isEmpty());
        assertEquals(Set.of(origin, block, speed), first.getVectors().keySet());
        assertNull(store.latestVector(origin).getDelta());
        assertNull(store.latestVector(speed).getRate());
        raw.point = new VecCoords(3.125, 64, -4);
        raw.cell = new Coords(3, 64, -4);
        raw.movement = Vec3d.of(-0.125, 0, 0);
        assertTrue(store.merge(sample(5, 2, "raw", raw)).isAccepted());
        assertTrue(store.merge(sample(5, 2, "copy", raw)).isAccepted());
        var position = store.latestVector(origin);
        assertEquals(first.getVectors().get(origin).getValue(), position.getPrevious());
        assertEquals(Vec3d.of(3, 0, -4), position.getDelta());
        assertEquals(5, position.getMagnitude(), 0);
        assertEquals(Vec3d.of(1.5, 0, -2), position.getRate());
        assertEquals(3.125, position.getValue().x(), 0);
        assertEquals(3, store.latestVector(block).getValue().x(), 0);
        assertEquals(Vec3d.of(-0.25, 0, 0), store.latestVector(speed).getDelta());
        assertEquals(Set.of("copy", "raw"), position.getSources());
        assertEquals(Long.valueOf(2), position.getObservations());

        assertTrue(store.merge(sample(5, 3, "next", raw)).isAccepted());
        assertNull(store.latestVector(origin).getRate());
        assertTrue(store.merge(sample(8, 4, "next", raw)).isAccepted());
        assertEquals(0, store.latestVector(origin).getMagnitude(), 0);
        assertEquals(Long.valueOf(5), store.latestVector(origin).getLastChangedTick());
        assertThrows(UnsupportedOperationException.class, first.getVectors()::clear);
    }

    @Test public void wrapsOnlyYawAndDoesNotCountAFullTurnAsChange() {
        var raw = new Angles();
        var yaw = key(ORIENTATION, YAW);
        var pitch = key(ORIENTATION, PITCH);
        assertTrue(store.merge(sample(1, 1, "a", raw)).isAccepted());
        raw.first = -179;
        raw.second = 90;
        assertTrue(store.merge(sample(3, 2, "a", raw)).isAccepted());
        assertEquals(2, store.latest(yaw).getDelta(), 0);
        assertEquals(1, store.latest(yaw).getRate(), 0);
        assertEquals(180, store.latest(pitch).getDelta(), 0);
        raw.first = 179;
        assertTrue(store.merge(sample(3, 3, "a", raw)).isAccepted());
        assertEquals(-2, store.latest(yaw).getDelta(), 0);
        assertNull(store.latest(yaw).getRate());
        raw.first += 360;
        assertTrue(store.merge(sample(5, 4, "a", raw)).isAccepted());
        assertEquals(0, store.latest(yaw).getDelta(), 0);
        assertEquals(Long.valueOf(3), store.latest(yaw).getLastChangedTick());
    }

    @Test public void skipsImplicitRelativeAndCollectionDataWithoutLosingOtherFacts() {
        var raw = new Object() {
            @InfoParam({HEALTH, CURRENT}) double amount = 9;
            @InfoParam(POSITION) Vec3d implicit = Vec3d.ZERO;
            @InfoParam(value = {POSITION, EYE}, unit = BLOCK) Vec3d noFrame = Vec3d.ZERO;
            @InfoParam(value = {POSITION, ENTITY_ORIGIN}, frame = WORLD) Vec3d noUnit = Vec3d.ZERO;
            @InfoParam(value = {VELOCITY, CURRENT}, frame = InfoFrame.SELF, unit = BLOCK_PER_TICK)
            Vec3d relative = Vec3d.ZERO;
            @InfoParam(value = {POSITION, TARGET, EYE}, frame = WORLD, unit = BLOCK) Vec3d other = Vec3d.ZERO;
            @InfoParam({POSITION, EVIDENCE}) List<Motion> list = List.of(new Motion());
            @InfoParam({VELOCITY, STATUS}) Map<String, Motion> map = Map.of("a", new Motion());
            @InfoParam({ORIENTATION, EVIDENCE}) Angles[] array = {new Angles()};
        };
        var result = store.merge(sample(1, 1, "a", raw));
        assertTrue(result.isAccepted());
        assertEquals(Set.of(key(HEALTH, CURRENT)), result.getValues().keySet());
        assertTrue(result.getVectors().isEmpty());
    }

    @Test public void rejectsBadSpatialValuesBeforeAnyMixedUpdateIsCommitted() {
        var raw = new Motion() {
            @InfoParam({HEALTH, CURRENT}) double amount = 20;
        };
        var first = store.merge(sample(10, 5, "a", raw));
        assertTrue(first.isAccepted());
        raw.point = new VecCoords(4, 64, 0);
        assertFalse(store.merge(sample(10, 5, "b", raw)).isAccepted());
        assertFalse(store.merge(sample(9, 6, "b", raw)).isAccepted());
        assertFalse(store.merge(sample(11, 4, "b", raw)).isAccepted());
        raw.amount = 14;
        raw.movement = Vec3d.of(1, Double.NaN, 2);
        assertFalse(store.merge(sample(11, 6, "b", raw)).isAccepted());
        var ambiguous = new Object() {
            @InfoParam({HEALTH, CURRENT}) double amount = 15;
            @InfoParam(value = {POSITION, ENTITY_ORIGIN, EYE}, frame = WORLD, unit = BLOCK)
            Vec3d point = Vec3d.ZERO;
        };
        assertFalse(store.merge(sample(11, 6, "b", ambiguous)).isAccepted());
        var wrongUnit = new Motion() {
            @InfoParam(value = {ORIENTATION, YAW}, frame = WORLD, unit = BLOCK) double angle = 45;
        };
        assertFalse(store.merge(sample(11, 6, "b", wrongUnit)).isAccepted());
        first.getValues().forEach((key, value) -> assertSame(value, store.latest(key)));
        first.getVectors().forEach((key, value) -> assertSame(value, store.latestVector(key)));
    }

    @Test public void sharesTheCapacityLimitAcrossScalarsAndVectors() {
        var raw = new Object() {
            @InfoParam({HEALTH, CURRENT}) double amount = 20;
            @InfoParam(value = {POSITION, ENTITY_ORIGIN}, frame = WORLD, unit = BLOCK)
            Vec3d point = Vec3d.ZERO;
        };
        for (int i = 0; i < 2048; ++i) {
            ref.id = new UUID(0, i);
            assertTrue(store.merge(sample(1, i, "a", raw)).isAccepted());
        }
        assertTrue(store.merge(sample(2, 2048, "a", raw)).isAccepted());
        ref.id = new UUID(0, 2048);
        assertFalse(store.merge(sample(2, 2049, "a", raw)).isAccepted());
        assertNull(store.latest(key(HEALTH, CURRENT)));
        assertNull(store.latestVector(key(POSITION, ENTITY_ORIGIN)));
    }
}
