package mcbot.aniruf.perception;

import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.REFERENCE_TTL_TICKS;
import static mcbot.aniruf.perception.scene.enums.SceneReferenceLiveStatus.*;
import static org.junit.Assert.*;

import java.util.Map;
import mcbot.aniruf.perception.scene.SceneReferenceLiveCheck;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import org.junit.Test;

public class SceneReferenceLiveCheckTest extends ObservationFixture {
    private final SceneReferenceResolver references = new SceneReferenceResolver();
    private final SceneReferenceLiveCheck live = new SceneReferenceLiveCheck(references, entities, this::inspect);

    @Test public void liveBlockReferenceStaysValidUntilDimensionBindingEntityOrBlockChanges() {
        var oak = new BlockRef("world", new Coords(5, 2, 6));
        var hit = new VecCoords(5.4, 2.6, 6.1);
        landmarkTypes.put(oak, "minecraft:oak_log");
        var frame = new SceneObservationFrame(40L, new VecCoords(0, 2.6, 0), 0f, 0f);
        String id = references.landmark(self, frame, hit, oak, "minecraft:oak_log");
        var param = new SceneReferenceParam(id, self, 41L);
        assertEquals(VALID, live.check(param).getStatus());
        assertEquals(hit, live.check(param).getLivePoint());

        assertEquals(WRONG_DIMENSION, live.check(new SceneReferenceParam(id,
                new AnirufRef(new EntityRef(self.uuid(), "other_dimension")), 41L)).getStatus());
        assertEquals(EXPIRED, live.check(new SceneReferenceParam(id, self, 40L + REFERENCE_TTL_TICKS)).getStatus());

        var vanished = ref(99);
        String entityId = references.entity(self, frame, vanished);
        var vanishedCheck = new SceneReferenceLiveCheck(references, entity -> null, this::inspect);
        assertEquals(REFERENCE_CHANGED, vanishedCheck.check(new SceneReferenceParam(entityId, self, 41L)).getStatus());

        landmarkTypes.put(oak, "minecraft:birch_log");
        assertEquals(REFERENCE_CHANGED, live.check(param).getStatus());
    }

    @Test public void publishingUsesSameFixtureAsResolver() {
        fieldHits = java.util.List.of(new VisionBlockHit(floor, 1d,
                Map.of(InteractBlockFace.NORTH, VecCoords.of(0, 1, 0))));
        landmarkTypes.put(floor, "stone");
        var frame = new SceneObservationFrame(10L, new VecCoords(0, 2.6, 0), 0f, 0f);
        String id = references.landmark(self, frame, VecCoords.of(0, 1, 0), floor, "stone");
        assertEquals(VALID, live.check(new SceneReferenceParam(id, self, 11L)).getStatus());
    }
}