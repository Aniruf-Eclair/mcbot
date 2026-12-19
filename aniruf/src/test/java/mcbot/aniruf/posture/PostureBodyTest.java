package mcbot.aniruf.posture;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import org.junit.Test;

public class PostureBodyTest {

    private static final UUID BODY_ID = UUID.randomUUID();

    @Test
    public void canSprint_foodBoundary() {
        EntitySnapshot body = snapshot(false, false);
        EntityDetailRead details = details("standing", List.of());
        assertFalse(PostureBody.canSprint(body, status(6), details));
        assertTrue(PostureBody.canSprint(body, status(7), details));
    }

    @Test
    public void canSprint_blocksFluidBlindnessAndCrouch() {
        EntitySnapshot body = snapshot(false, false);
        assertFalse(PostureBody.canSprint(snapshot(true, false), status(10), details("standing", List.of())));
        assertFalse(PostureBody.canSprint(snapshot(false, true), status(10), details("standing", List.of())));
        assertFalse(PostureBody.canSprint(body, status(10), details("crouching", List.of())));
        assertFalse(PostureBody.canSprint(body, status(10), details("standing", List.of(blindness()))));
    }

    @Test
    public void geometry_keepsStandingClearanceHeightWhileCrouching() {
        var geometry = PostureBody.geometry(details("crouching", List.of()), ref());
        assertEquals(1.8f, geometry.getStandingHeight(), 1.e-6f);
    }

    @Test
    public void matches_checksUuidAndRef() {
        AnirufRef self = new AnirufRef(ref());
        EntitySnapshot body = snapshot(false, false);
        assertTrue(PostureBody.matches(self, body));
        assertFalse(PostureBody.matches(self, new EntitySnapshot(
                new EntityRef(UUID.randomUUID(), "minecraft:overworld"),
                true,
                body.placement(),
                body.identity(),
                body.kinematics(),
                body.view(),
                body.vitals())));
    }

    private static EntityRef ref() {
        return new EntityRef(BODY_ID, "minecraft:overworld");
    }

    private static EntitySnapshot snapshot(boolean inWater, boolean inLava) {
        EntityRef entityRef = ref();
        return new EntitySnapshot(
                entityRef,
                true,
                new EntityPlacement(VecCoords.of(0, 64, 0), new Coords(0, 64, 0), 1L, 0),
                new EntityIdentity(BODY_ID, "Test", "minecraft:player"),
                new EntityKinematics(VecCoords.of(0, 0, 0), true, inWater, inLava),
                Optional.empty(),
                Optional.empty());
    }

    private static AnirufStatusResult status(int food) {
        var result = new AnirufStatusResult();
        result.setFoodLevel(food);
        return result;
    }

    private static EntityDetailRead details(String pose, List<EntityEffectView> effects) {
        return new EntityDetailRead() {
            @Override
            public EntityGeometryView geometry(EntityRef entity) {
                float height = "crouching".equals(pose) ? 1.5f : 1.8f;
                return new EntityGeometryView(pose, 0.6f, height, 1.62f,
                        new Box3d(-0.3, 64, -0.3, 0.3, 64 + height, 0.3));
            }

            @Override
            public Optional<List<EntityEffectView>> effects(EntityRef entity) {
                return Optional.of(effects);
            }

            @Override
            public Optional<mcbot.platform.api.entity.detail.domain.EntityEquipmentView> equipment(EntityRef entity) {
                return Optional.empty();
            }

            @Override
            public Optional<AnirufItemStackView> droppedItem(EntityRef entity) {
                return Optional.empty();
            }
        };
    }

    private static EntityEffectView blindness() {
        return new EntityEffectView(PostureBody.BLINDNESS_EFFECT_ID, 0, 100, false, true, true);
    }
}