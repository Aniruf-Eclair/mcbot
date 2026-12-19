package mcbot.attention.information;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import org.junit.Test;

public class InformationStoreTest {
    private static final UUID ID = new UUID(0, 1);
    private static final InformationKey NOW = new InformationKey("world", ID, HEALTH, CURRENT);
    private static final InformationKey LIMIT = new InformationKey("world", ID, HEALTH, CAPACITY);
    private final InformationStore store = new InformationStore();

    private static final class Ref {
        @InfoParam(IDENTITY) UUID id = ID;
        @InfoParam(DIMENSION) String world = "world";
    }

    private static final class Reading {
        @InfoParam({CAPACITY, HEALTH}) Double ceiling = 20.;
        @InfoParam({CURRENT, HEALTH, EVIDENCE}) Double amount = 20.;
    }

    private static final class Nested {
        @InfoParam(REFERENCE) Ref reference = new Ref();
        @InfoParam({HEALTH, STATUS}) Optional<Reading> payload = Optional.of(new Reading());
    }

    private static ObservationParam sample(long tick, long id, String source, Object subject, Object result) {
        return new ObservationParam(tick, id, source, Set.of(SELF, VITAL, OBSERVATION), subject, result);
    }

    @Test public void mergesRepeatedProjectionsAndCountsIndependentSamples() {
        var raw = new Reading();
        var first = store.merge(sample(100, 1, "a", new Ref(), raw));
        assertEquals(Set.of(NOW, LIMIT), first.getValues().keySet());
        assertNull(store.latest(NOW).getDelta());
        assertNull(store.latest(NOW).getLastChangedTick());
        for (int i = 0; i < 4; i++) assertTrue(store.merge(sample(100, 1, "b", null, new Nested())).isAccepted());
        assertEquals(Set.of("a", "b"), store.latest(NOW).getSources());
        assertEquals(Long.valueOf(1), store.latest(LIMIT).getObservations());
        assertEquals(Set.of("a"), first.getValues().get(NOW).getSources());

        assertTrue(store.merge(sample(100, 2, "a", new Ref(), raw)).isAccepted());
        raw.amount = 14.;
        assertEquals(20., store.latest(NOW).getValue(), 0);
        assertTrue(store.merge(sample(101, 3, "a", new Ref(), raw)).isAccepted());
        var latest = store.latest(NOW);
        assertEquals(14., latest.getValue(), 0);
        assertEquals(20., latest.getPrevious(), 0);
        assertEquals(-6., latest.getDelta(), 0);
        assertEquals(Long.valueOf(3), latest.getObservations());
        assertEquals(Long.valueOf(101), latest.getLastChangedTick());
        assertNull(store.latest(LIMIT).getLastChangedTick());
        store.merge(sample(102, 4, "c", new Ref(), raw));
        assertEquals(Long.valueOf(102), store.latest(NOW).getTick());
        assertEquals(Long.valueOf(101), store.latest(NOW).getLastChangedTick());
    }

    @Test public void conflictingLateAndReplayedSamplesNeverPartiallyCommit() {
        var raw = new Reading();
        var first = store.merge(sample(100, 5, "a", new Ref(), raw));
        raw.ceiling = 30.;
        assertFalse(store.merge(sample(100, 5, "b", new Ref(), raw)).isAccepted());
        assertFalse(store.merge(sample(100, 4, "b", new Ref(), raw)).isAccepted());
        assertFalse(store.merge(sample(99, 6, "b", new Ref(), raw)).isAccepted());
        raw.ceiling = Double.NaN;
        assertFalse(store.merge(sample(100, 6, "b", new Ref(), raw)).isAccepted());
        first.getValues().forEach((key, state) -> assertSame(state, store.latest(key)));
    }

    @Test public void rejectsMissingIdentityAmbiguousRolesAndPredictions() {
        assertFalse(store.merge(null).isAccepted());
        assertFalse(store.merge(sample(1, 1, "a", null, new Reading())).isAccepted());
        assertFalse(store.merge(sample(1, 1, "a", new Ref(), null)).isAccepted());
        var ambiguous = new Object() {
            @InfoParam(HEALTH) double unqualified = 1;
            @InfoParam({HEALTH, CAPACITY}) double qualified = 20;
        };
        assertFalse(store.merge(sample(1, 1, "a", new Ref(), ambiguous)).isAccepted());
        var forecast = new ObservationParam(1L, 1L, "a", Set.of(OBSERVATION, PREDICTION), new Ref(), new Reading());
        assertFalse(store.merge(forecast).isAccepted());
        var nested = new Nested();
        nested.reference.id = new UUID(0, 2);
        assertFalse(store.merge(sample(1, 1, "a", new Ref(), nested)).isAccepted());
        assertNull(store.latest(NOW));
        assertNull(store.latest(LIMIT));
    }

    @Test public void acceptsAnyExplicitNumericAttributeWithoutImportingRelatedObjectsOrEstimates() {
        var item = new Object() {
            @InfoParam({DETAIL, DURABILITY, CURRENT}) int remaining = 0;
            @InfoParam({DURABILITY, STATUS, CAPACITY}) int total = 12;
            @InfoParam({DURABILITY, PREVIOUS}) int before = 1;
            @InfoParam({DURABILITY, EXPECTED}) int forecast = 8;
            @InfoParam({DURABILITY, DELTA}) int change = -1;
            @InfoParam({DURABILITY, TREND}) int trend = -2;
            @InfoParam({TARGET, HEALTH, CURRENT}) double target = 1;
            @InfoParam({HEALTH, EXPECTED}) Reading planned = new Reading();
            @InfoParam({HEALTH, ParamTag.COLLECTION}) Reading[] group = {new Reading()};
            @InfoParam({STATUS, EVIDENCE, DETAIL, CURRENT}) int unrelated = 99;
        };
        var result = store.merge(sample(1, 1, "a", new Ref(), item));
        var current = new InformationKey("world", ID, DURABILITY, CURRENT);
        var capacity = new InformationKey("world", ID, DURABILITY, CAPACITY);
        assertEquals(Set.of(current, capacity), result.getValues().keySet());
        assertEquals(0., store.latest(current).getValue(), 0);
        assertEquals(12., store.latest(capacity).getValue(), 0);
    }

    @Test public void conflictingAttributesOrQualifiersRejectTheEntireObservation() {
        var first = store.merge(sample(1, 1, "a", new Ref(), new Reading()));
        var attributes = new Object() {
            @InfoParam({HEALTH, CURRENT}) double changed = 1;
            @InfoParam({HUNGER, ARMOR, CURRENT}) int ambiguous = 3;
        };
        var qualifiers = new Object() {
            @InfoParam({HEALTH, CURRENT}) double changed = 2;
            @InfoParam({ARMOR, CURRENT, EXPECTED}) int ambiguous = 4;
        };
        assertFalse(store.merge(sample(2, 2, "b", new Ref(), attributes)).isAccepted());
        assertFalse(store.merge(sample(2, 2, "b", new Ref(), qualifiers)).isAccepted());
        first.getValues().forEach((key, state) -> assertSame(state, store.latest(key)));
    }

    @Test public void isolatesSubjectsDimensionsAndBindings() {
        assertTrue(store.merge(sample(1, 1, "a", new Ref(), new Reading())).isAccepted());
        var other = new Ref();
        other.world = "other";
        assertTrue(store.merge(sample(1, 1, "a", other, new Reading())).isAccepted());
        assertNotNull(store.latest(new InformationKey("other", ID, HEALTH, CURRENT)));
        other.id = new UUID(0, 2);
        assertTrue(store.merge(sample(1, 1, "a", other, new Reading())).isAccepted());
        assertNotNull(store.latest(new InformationKey("other", other.id, HEALTH, CURRENT)));
        assertNull(new InformationStore().latest(NOW));
        assertEquals(Long.valueOf(1), store.latest(NOW).getObservations());
    }
}
