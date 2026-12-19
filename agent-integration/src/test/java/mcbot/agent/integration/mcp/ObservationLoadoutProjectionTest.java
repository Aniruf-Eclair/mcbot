package mcbot.agent.integration.mcp;

import static org.junit.Assert.*;

import java.util.List;
import mcbot.aniruf.perception.survey.domain.LoadoutView;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import org.junit.Test;

public class ObservationLoadoutProjectionTest {

    @Test
    public void notSampledWhenInventorySectionMissing() {
        var applied = new PerceptionParam(List.of(PerceptionSection.visible), 12d, null, null, null, null);
        var result = empty(applied);
        var snap = ObservationLoadoutProjection.fromPerception(result, 10L);
        assertEquals("not_sampled", snap.structured().getStatus());
        assertFalse(snap.overlay().paintsHud());
    }

    @Test
    public void unauthorizedWhenInventoryRequestedButAbsent() {
        var applied = new PerceptionParam(List.of(PerceptionSection.inventory), 12d, null, null, null, null);
        var result = empty(applied);
        var snap = ObservationLoadoutProjection.fromPerception(result, 10L);
        assertEquals("unauthorized", snap.structured().getStatus());
        assertFalse(snap.overlay().paintsHud());
    }

    @Test
    public void sampledKeepsNativeSlotIndices() {
        var slots = List.of(slot(3, "minecraft:golden_apple", 2), slot(12, "minecraft:potion", 1));
        var inventory = new LoadoutView.Inventory(9L, 36, 3, slots, List.of());
        var snap = ObservationLoadoutProjection.Snapshot.sampled(inventory);
        assertEquals("sampled", snap.structured().getStatus());
        assertEquals(3, snap.structured().getSelectedHotbarSlot().intValue());
        assertEquals(12, snap.structured().getItems().get(1).getSlot().intValue());
        assertNull(snap.structured().getItems().get(1).getEffect());
        assertTrue(snap.overlay().paintsHud());
        assertEquals(9, snap.overlay().getHotbar().size());
        assertTrue(snap.overlay().getSideLeft().isEmpty());
        assertTrue(snap.overlay().getSideRight().isEmpty());
    }

    @Test
    public void itemIdsAloneDoNotPopulateSideSlots() {
        var slots = List.of(slot(0, "minecraft:torch", 16), slot(1, "minecraft:golden_pickaxe", 1),
                slot(9, "minecraft:bread", 3));
        var inventory = new LoadoutView.Inventory(40L, 36, 0, slots, List.of());
        var snap = ObservationLoadoutProjection.Snapshot.sampled(inventory);
        assertTrue(snap.overlay().getSideLeft().isEmpty());
        assertTrue(snap.overlay().getSideRight().isEmpty());
        assertEquals(3, snap.structured().getItems().size());
    }

    @Test
    public void ownerMarkedSlotsAppearOnSidesOnly() {
        var bread = slot(9, "minecraft:bread", 1);
        var slots = List.of(slot(0, "minecraft:torch", 1), bread);
        var inventory = new LoadoutView.Inventory(50L, 36, 0, slots, List.of(bread));
        var snap = ObservationLoadoutProjection.Snapshot.sampled(inventory);
        assertEquals(1, snap.overlay().getSideLeft().size());
        assertEquals("minecraft:bread", snap.overlay().getSideLeft().get(0).getItemId());
        assertTrue(snap.overlay().getSideRight().isEmpty());
    }

    @Test
    public void expiredSnapshotReportsGap() {
        var inventory = new LoadoutView.Inventory(1L, 36, 0, List.of(slot(0, "minecraft:bread", 1)), List.of());
        var applied = new PerceptionParam(List.of(PerceptionSection.inventory), 12d, null, null, null, null);
        var result = empty(applied);
        try {
            var field = PerceptionResult.class.getDeclaredField("inventory");
            field.setAccessible(true);
            field.set(result, inventory);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        var snap = ObservationLoadoutProjection.fromPerception(result, 20L);
        assertEquals("expired", snap.structured().getStatus());
        assertTrue(snap.structured().getItems().isEmpty());
    }

    @Test
    public void freshSampleWithRealTickNotExpiredWhenObservationTickUnknown() {
        var inventory = new LoadoutView.Inventory(100L, 36, 0, List.of(slot(0, "minecraft:bread", 1)), List.of());
        var applied = new PerceptionParam(List.of(PerceptionSection.inventory), 12d, null, null, null, null);
        var result = empty(applied);
        try {
            var field = PerceptionResult.class.getDeclaredField("inventory");
            field.setAccessible(true);
            field.set(result, inventory);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        var snap = ObservationLoadoutProjection.fromPerception(result, null);
        assertEquals("sampled", snap.structured().getStatus());
        assertEquals(1, snap.structured().getItems().size());
    }

    @Test
    public void missingSampleTickIsUnverifiedNotExpired() {
        var inventory = new LoadoutView.Inventory(null, 36, 0, List.of(slot(0, "minecraft:bread", 1)), List.of());
        var applied = new PerceptionParam(List.of(PerceptionSection.inventory), 12d, null, null, null, null);
        var result = empty(applied);
        try {
            var field = PerceptionResult.class.getDeclaredField("inventory");
            field.setAccessible(true);
            field.set(result, inventory);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        var snap = ObservationLoadoutProjection.fromPerception(result, 30L);
        assertEquals("unverified", snap.structured().getStatus());
        assertEquals("missing_sample_tick", snap.structured().getReason());
    }

    private static PerceptionResult empty(PerceptionParam applied) {
        return new PerceptionResult(applied, List.of(), false, null, List.of(), List.of(), List.of(), null,
                null, null, null, null);
    }

    private static LoadoutView.Slot slot(int index, String id, int count) {
        return new LoadoutView.Slot(index, new LoadoutView.Stack(id, count, null));
    }
}