package mcbot.platform.api.entity.vision;

import static org.junit.Assert.*;

import com.google.gson.Gson;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import org.junit.Test;

public class VisionReadTest {
    @Test
    public void blockStateCapabilityIsOptionalAndInternal() throws ReflectiveOperationException {
        var block = new BlockRef("test", new Coords(3, 4, 5));
        var point = new VecCoords(3, 4.5, 5.5);
        var face = InteractBlockFace.WEST;
        var legacy = new RaycastResult(RaycastHitKind.BLOCK, point, 1, Optional.of(block),
                Optional.empty(), Optional.of(face));
        var known = new RaycastResult(RaycastHitKind.BLOCK, point, 1, Optional.of(block),
                Optional.empty(), Optional.of(face), true);
        assertNull(legacy.hasBlockEntity());
        assertEquals(Boolean.TRUE, known.hasBlockEntity());
        assertEquals(legacy.toString(), known.toString());
        var sample = new VisionBlockHit(block, 1d, Map.of(face, point));
        var tagged = new VisionBlockHit(block, 1d, Map.of(face, point), known.hasBlockEntity());
        assertNull(sample.getHasBlockEntity());
        assertEquals(Boolean.TRUE, tagged.getHasBlockEntity());
        assertEquals(sample.toString(), tagged.toString());
        var gson = new Gson();
        assertEquals(gson.toJsonTree(sample), gson.toJsonTree(tagged));
        for (var type : List.of(RaycastResult.class, VisionBlockHit.class)) {
            var field = type.getDeclaredField("hasBlockEntity");
            assertTrue(Modifier.isTransient(field.getModifiers()));
            assertEquals(Set.of(ParamTag.STATUS), Set.of(field.getAnnotation(InfoParam.class).value()));
        }
    }

    @Test
    public void observerHostilityIsOptionalAndInternal() throws ReflectiveOperationException {
        var entity = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var pos = new VecCoords(1, 2, 3);
        var legacy = new VisionEntityHit(entity, 4d, pos);
        assertSame(entity, legacy.entity());
        assertEquals(4d, legacy.distance(), 0d);
        assertSame(pos, legacy.hitPos());
        assertNull(legacy.hostileToObserver());
        assertNull(new VisionEntityHit(entity, 4d, pos, null).hostileToObserver());
        assertEquals(Boolean.FALSE, new VisionEntityHit(entity, 4d, pos, false).hostileToObserver());
        var hostile = new VisionEntityHit(entity, 4d, pos, true);
        assertEquals(Boolean.TRUE, hostile.hostileToObserver());

        var field = VisionEntityHit.class.getDeclaredField("hostileToObserver");
        assertTrue(Modifier.isTransient(field.getModifiers()));
        assertEquals(Set.of(ParamTag.THREAT, ParamTag.CURRENT), Set.of(field.getAnnotation(InfoParam.class).value()));
        assertThrows(NoSuchMethodException.class, () -> VisionEntityHit.class.getMethod("hostileToObserver", Boolean.class));
        var gson = new Gson();
        var json = gson.toJsonTree(hostile).getAsJsonObject();
        assertEquals(Set.of("entity", "distance", "hitPos"), json.keySet());
        assertEquals(gson.toJsonTree(legacy), json);
        assertEquals(legacy.toString(), hostile.toString());
    }

    @Test
    public void existingCallersNeedNoBlockScanOrObserverContext() {
        var eye = new VecCoords(0.0, 1.625, 0.0);
        var query = new VisionQueryParam(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        query.setMaxRange(12);
        query.setPickRay(true);
        VisionRead legacy = param -> new VisionQueryResult(eye, 0f, 0f, Optional.empty(), List.of());
        assertFalse(legacy.supportsBlockRaySlices());
        assertNull(query.getBlockRaySlice());
        assertNull(query.getBlockTarget());
        assertNull(query.getMaxBlockHits());
        assertTrue(legacy.query(query).blockHits().isEmpty());
        var ray = new RaycastParam(query.getObserver().dimensionKey(), eye, null,
                new VecCoords(0, 0, 1), 12, true, false, false);
        assertNull(ray.getObserver());
        var miss = new RaycastResult(RaycastHitKind.MISS, eye, 0, Optional.empty(), Optional.empty());
        assertTrue(miss.face().isEmpty());
        assertNull(miss.hasBlockEntity());
    }
}
