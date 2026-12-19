package mcbot.attention.information;

import static mcbot.common.information.enums.ParamTag.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.nearby.NearbyScan;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.QueryFrame;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.*;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryParam;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import org.junit.Test;

public class SpatialObservationIntegrationTest {
    private final AnirufRef self = new AnirufRef(new EntityRef(new UUID(0, 1), "overworld"));
    private final EntityRef sheep = new EntityRef(new UUID(0, 2), self.dimensionKey());

    private InformationKey key(ParamTag attribute, ParamTag role) {
        return new InformationKey(sheep.dimensionKey(), sheep.uuid(), attribute, role);
    }

    private static Set<MethodTag> tags(Class<?> port, String name, Class<?>... parameters) throws NoSuchMethodException {
        return Set.of(port.getMethod(name, parameters).getAnnotation(InfoMethod.class).value());
    }

    private EntitySnapshot snapshot(EntityRef ref, Optional<EntityView> view) {
        int x = ref.equals(sheep) ? 3 : 0;
        String type = ref.equals(sheep) ? "minecraft:sheep" : "minecraft:player";
        var placement = new EntityPlacement(VecCoords.of(x + 0.5, 64, 0.5), new Coords(x, 64, 0), 7L, 1);
        return new EntitySnapshot(ref, true, placement, new EntityIdentity(ref.uuid(), type, type),
                new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false), view, Optional.empty());
    }

    @Test public void mergesNearbyCenterProjectionsAndTracksAStationarySheepTurningItsHead() throws Exception {
        var store = new InformationStore();
        var worldTags = tags(WorldEntitiesRead.class, "query", WorldEntitiesQueryParam.class);
        var entityTags = tags(EntityRead.class, "read", EntityRef.class);
        var nearbyTags = tags(NearbyQuery.class, "read", QueryFrame.class, NearbyParam.class);
        var entry = new WorldEntityRefEntry(sheep, Optional.of(VecCoords.of(3.5, 64.7, 0.5)));
        WorldEntitiesRead world = param -> new WorldEntitiesQueryResult(List.of(entry));
        var eye = VecCoords.of(3.5, 65.2, 0.5);
        var views = List.of(new EntityView(170, 5, eye, Optional.of(165f), Optional.of(179f)),
                new EntityView(170, 5, eye, Optional.empty(), Optional.of(-179f))).iterator();
        EntityRead entities = ref -> snapshot(ref, ref.equals(sheep) ? Optional.of(views.next()) : Optional.empty());
        var nearby = new NearbyQuery(new NearbyScan(new PostureQuery(entities, null), world), entities);
        var center = key(POSITION, BOUNDING_BOX_CENTER);
        var head = key(ORIENTATION, HEAD_YAW);
        var body = key(ORIENTATION, BODY_YAW);

        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            for (long id = 1; id <= 2; id++) {
                var reply = queue.submit(nearby, new NearbyParam(8., 1));
                queue.tick(100 + 2 * (id - 1));
                var result = reply.getNow(null);
                assertNotNull(result);
                var tick = result.getSampleTick();
                var match = result.getEntities().get(0);
                assertTrue(store.merge(new ObservationParam(tick, id, "world", worldTags, null, entry)).isAccepted());
                var location = store.merge(new ObservationParam(tick, id, "nearby", nearbyTags, null, match.getLocation()));
                assertEquals(Set.of(center), location.getVectors().keySet());
                assertEquals(Set.of("world", "nearby"), store.latestVector(center).getSources());
                assertEquals(id, store.latestVector(center).getObservations().longValue());
                var snapshot = store.merge(new ObservationParam(tick, id, "entity", entityTags, null, match.getSnapshot()));
                assertEquals(Set.of(key(POSITION, ENTITY_ORIGIN), key(POSITION, BLOCK_CELL), key(POSITION, EYE),
                        key(VELOCITY, CURRENT)), snapshot.getVectors().keySet());
                assertEquals(id == 1, snapshot.getValues().containsKey(body));
            }
        }
        Map.of(center, Vec3d.of(3.5, 64.7, 0.5), key(POSITION, ENTITY_ORIGIN), Vec3d.of(3.5, 64, 0.5),
                key(POSITION, BLOCK_CELL), Vec3d.of(3, 64, 0), key(POSITION, EYE), Vec3d.of(3.5, 65.2, 0.5),
                key(VELOCITY, CURRENT), Vec3d.ZERO).forEach((key, expected) -> {
            var state = store.latestVector(key);
            assertEquals(expected, state.getValue());
            assertEquals(0, state.getMagnitude(), 0);
            assertNull(state.getLastChangedTick());
        });
        assertEquals(170, store.latest(key(ORIENTATION, YAW)).getValue(), 0);
        assertEquals(5, store.latest(key(ORIENTATION, PITCH)).getValue(), 0);
        assertEquals(165, store.latest(body).getValue(), 0);
        assertEquals(Long.valueOf(100), store.latest(body).getTick());
        assertEquals(2, store.latest(head).getDelta(), 0);
        assertEquals(1, store.latest(head).getRate(), 0);
        assertEquals(Long.valueOf(102), store.latest(head).getLastChangedTick());
    }
}
