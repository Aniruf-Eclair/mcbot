package mcbot.attention.information;

import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.*;
import org.junit.Test;

public class HealthObservationIntegrationTest {
    private final AnirufRef self = new AnirufRef(new EntityRef(new UUID(0, 1), "overworld"));
    private final InformationKey current = key(HEALTH, CURRENT);
    private final InformationKey capacity = key(HEALTH, CAPACITY);
    private final InformationStore store = new InformationStore();

    private InformationKey key(ParamTag attribute, ParamTag role) {
        return new InformationKey(self.dimensionKey(), self.uuid(), attribute, role);
    }

    private static Set<MethodTag> readTags(Class<?> port, Class<?>... parameters) throws NoSuchMethodException {
        return Set.of(port.getMethod("read", parameters).getAnnotation(InfoMethod.class).value());
    }

    private static EntitySnapshot snapshot(EntityRef ref, float health) {
        var position = new EntityPlacement(VecCoords.of(0, 64, 0), new Coords(0, 64, 0), 3L, 1);
        return new EntitySnapshot(ref, true, position, new EntityIdentity(ref.uuid(), "player", "minecraft:player"),
                new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false), Optional.empty(),
                Optional.of(new EntityVitals(health, 20)));
    }

    @Test public void mergesCachedStatusProjectionsAndIndependentEntityObservations() throws Exception {
        var platformTags = readTags(AnirufStatusRead.class, AnirufRef.class);
        var queryTags = readTags(StatusQuery.class, QueryFrame.class, StatusParam.class);
        var entityTags = readTags(EntityRead.class, EntityRef.class);
        var food = key(HUNGER, CURRENT);
        var saturation = key(SATURATION, CURRENT);
        var air = key(OXYGEN, CURRENT);
        var maxAir = key(OXYGEN, CAPACITY);
        var armor = key(ARMOR, CURRENT);
        var first = Map.of(current, 20., capacity, 20., food, 20., saturation, 3.25, air, -7., maxAir, 300., armor, 0.);
        var reads = new ArrayList<AnirufStatusResult>();
        var query = new StatusQuery(ref -> {
            assertEquals(self, ref);
            var raw = new AnirufStatusResult();
            raw.setHealth(reads.isEmpty() ? 20f : 16f);
            raw.setMaxHealth(20f);
            raw.setFoodLevel(reads.isEmpty() ? 20 : 18);
            raw.setSaturationLevel(reads.isEmpty() ? 3.25f : 0f);
            raw.setAirSupply(reads.isEmpty() ? -7 : 0);
            raw.setMaxAirSupply(reads.isEmpty() ? 300 : null);
            raw.setArmorValue(reads.isEmpty() ? 0 : 4);
            reads.add(raw);
            return raw;
        }, null);

        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var a = queue.submit(query, new StatusParam(false));
            var b = queue.submit(query, new StatusParam(false));
            queue.tick(100);
            assertEquals(1, reads.size());
            var full = store.merge(new ObservationParam(100L, 1L, "platform", platformTags, self, reads.get(0)));
            assertEquals(first.keySet(), full.getValues().keySet());
            for (var reply : List.of(a, b)) {
                var result = reply.getNow(null);
                assertNotNull(result);
                assertTrue(store.merge(new ObservationParam(100L, 1L, "query", queryTags, self, result)).isAccepted());
            }
            // Disagreement on one attribute cannot add a source to the other six.
            reads.get(0).setAirSupply(0);
            assertFalse(store.merge(new ObservationParam(100L, 1L, "conflict", platformTags, self, reads.get(0)))
                    .isAccepted());
            first.forEach((key, value) -> {
                var state = store.latest(key);
                assertEquals(value, state.getValue());
                assertEquals(Set.of("platform", "query"), state.getSources());
                assertEquals(Long.valueOf(1), state.getObservations());
            });

            // Same tick and same values, but a separate read with identity inside the snapshot.
            var independent = new ObservationParam(100L, 2L, "entity", entityTags, null, snapshot(self.entity(), 20));
            assertEquals(Set.of(current, capacity), store.merge(independent).getValues().keySet());
            assertEquals(Long.valueOf(2), store.latest(current).getObservations());

            var changed = queue.submit(query, new StatusParam(false));
            queue.tick(101);
            assertEquals(2, reads.size());
            var next = store.merge(new ObservationParam(101L, 3L, "query", queryTags, self, changed.getNow(null)));
            assertEquals(Set.of(current, capacity, food, saturation, air, armor), next.getValues().keySet());
            Map.of(food, -2., saturation, -3.25, air, 7., armor, 4.).forEach((key, delta) -> {
                var state = store.latest(key);
                assertEquals(first.get(key), state.getPrevious());
                assertEquals(delta, state.getDelta());
                assertEquals(Long.valueOf(101), state.getLastChangedTick());
                assertEquals(Long.valueOf(2), state.getObservations());
                assertEquals(Set.of("query"), state.getSources());
            });
            assertEquals(300., store.latest(maxAir).getValue(), 0);
            assertEquals(Long.valueOf(100), store.latest(maxAir).getTick());
            assertEquals(Set.of("platform", "query"), store.latest(maxAir).getSources());
        }
        assertTrue(store.merge(new ObservationParam(102L, 4L, "entity", entityTags, null,
                snapshot(self.entity(), 14))).isAccepted());
        var latest = store.latest(current);
        assertEquals(16., latest.getPrevious(), 0);
        assertEquals(14., latest.getValue(), 0);
        assertEquals(-2., latest.getDelta(), 0);
        assertEquals(Long.valueOf(102), latest.getLastChangedTick());
        assertEquals(Long.valueOf(4), latest.getObservations());
        assertEquals(20., store.latest(capacity).getValue(), 0);
        assertNull(store.latest(capacity).getLastChangedTick());
    }

    @Test public void rejectsConflictingSnapshotIdentityEvenAtEqualHealth() throws Exception {
        var tags = readTags(EntityRead.class, EntityRef.class);
        var other = new EntityRef(new UUID(0, 2), self.dimensionKey());
        assertTrue(store.merge(new ObservationParam(100L, 1L, "entity", tags, null, snapshot(self.entity(), 16)))
                .isAccepted());
        var equal = snapshot(other, 16);
        assertFalse(store.merge(new ObservationParam(101L, 2L, "entity", tags, self, equal)).isAccepted());
        assertTrue(store.merge(new ObservationParam(101L, 2L, "entity", tags, other, equal)).isAccepted());
        assertEquals(Long.valueOf(100), store.latest(current).getTick());
        var otherKey = new InformationKey(other.dimensionKey(), other.uuid(), HEALTH, CURRENT);
        assertEquals(Long.valueOf(101), store.latest(otherKey).getTick());
    }
}
