package mcbot.agent.integration.mcp;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import mcbot.agent.context.domain.StructuredObservationPack.ItemFact;
import mcbot.agent.context.domain.StructuredObservationPack.SelfItemsSection;
import mcbot.aniruf.perception.survey.domain.LoadoutView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.attention.visual.encoding.domain.VisionLoadoutSnapshot;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay;

/** Maps already-sampled perception loadout into neutral structured and paint snapshots. */
public final class ObservationLoadoutProjection {
    private static final int MAX_SIDE = 5;
    private static final int LOADOUT_MAX_AGE_TICKS = 8;

    private ObservationLoadoutProjection() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    public static Snapshot fromPerception(@InfoParam(ParamTag.RESULT) PerceptionResult result,
            @InfoParam(ParamTag.SAMPLE_TICK) Long observationTick) {
        if (result == null || result.getApplied() == null) {
            return Snapshot.gap("not_sampled", null);
        }
        boolean requested = result.getApplied().getSections().contains(PerceptionSection.inventory);
        if (!requested) return Snapshot.gap("not_sampled", null);
        var inventory = result.getInventory();
        if (inventory == null) {
            String reason = result.getIssues() == null ? null
                    : result.getIssues().stream().filter(i -> "inventory".equals(i.getField()))
                            .map(PerceptionResult.Issue::getReason).findFirst().orElse("inventory_unavailable");
            return Snapshot.gap("unauthorized", reason);
        }
        Long sampleTick = inventory.getSampleTick();
        if (sampleTick == null) {
            return Snapshot.gap("unverified", "missing_sample_tick");
        }
        if (observationTick != null && observationTick > 0) {
            long age = observationTick - sampleTick;
            if (age < 0 || age > LOADOUT_MAX_AGE_TICKS) {
                return Snapshot.gap("expired", "sample_age=" + age);
            }
        }
        return Snapshot.sampled(inventory);
    }

    public record Snapshot(SelfItemsSection structured, VisionInventoryOverlay overlay,
            VisionLoadoutSnapshot paint) {
        public static Snapshot gap(String status, String reason) {
            var section = new SelfItemsSection(status, reason, null, null, List.of());
            var overlay = new VisionInventoryOverlay(status, reason, null, null, List.of(), List.of(), List.of(),
                    List.of());
            var paint = new VisionLoadoutSnapshot(status, reason, null, null, List.of(), List.of(), List.of());
            return new Snapshot(section, overlay, paint);
        }

        public static Snapshot sampled(LoadoutView.Inventory inventory) {
            var occupied = inventory.getOccupied() == null ? List.<LoadoutView.Slot>of() : inventory.getOccupied();
            var items = new ArrayList<ItemFact>();
            var hotbar = new LoadoutView.Slot[9];
            var bySlot = new HashMap<Integer, LoadoutView.Slot>();
            for (var slot : occupied) {
                if (slot == null || slot.getSlot() == null) continue;
                bySlot.put(slot.getSlot(), slot);
                if (slot.getSlot() >= 0 && slot.getSlot() <= 8) hotbar[slot.getSlot()] = slot;
                items.add(fact(slot));
            }
            items.sort(Comparator.comparing(ItemFact::getSlot));
            var section = new SelfItemsSection("sampled", null, inventory.getSampleTick(),
                    inventory.getSelectedHotbarIndex(), List.copyOf(items));
            var overlay = overlayFrom(inventory, hotbar, bySlot);
            var paint = toPaintSnapshot(overlay);
            return new Snapshot(section, overlay, paint);
        }
    }

    private static ItemFact fact(LoadoutView.Slot slot) {
        var stack = slot.getStack();
        String id = stack == null ? null : stack.getItemId();
        int count = stack == null || stack.getCount() == null ? 0 : stack.getCount();
        return new ItemFact(slot.getSlot(), id, count, shortLabel(id), null);
    }

    private static VisionInventoryOverlay overlayFrom(LoadoutView.Inventory inventory, LoadoutView.Slot[] hotbar,
            Map<Integer, LoadoutView.Slot> bySlot) {
        var hotbarEntries = new ArrayList<VisionInventoryOverlay.Entry>();
        for (int i = 0; i < 9; i++) hotbarEntries.add(entry(i, hotbar[i]));
        var main = new ArrayList<VisionInventoryOverlay.Entry>();
        for (var slot : bySlot.values()) {
            if (slot.getSlot() != null && slot.getSlot() >= 9 && slot.getSlot() <= 35) main.add(entry(slot.getSlot(), slot));
        }
        main.sort(Comparator.comparingInt(VisionInventoryOverlay.Entry::getNativeSlot));
        var marked = inventory.getRelevantHandling() == null ? List.<LoadoutView.Slot>of() : inventory.getRelevantHandling();
        var handling = new ArrayList<VisionInventoryOverlay.Entry>();
        for (var slot : marked) {
            if (slot == null || slot.getSlot() == null) continue;
            var stack = slot.getStack();
            if (stack == null || stack.getItemId() == null) continue;
            handling.add(entry(slot.getSlot(), slot));
        }
        handling.sort(Comparator.comparingInt(VisionInventoryOverlay.Entry::getNativeSlot));
        var sides = splitSides(handling);
        return new VisionInventoryOverlay(null, null, inventory.getSampleTick(), inventory.getSelectedHotbarIndex(),
                List.copyOf(hotbarEntries), List.copyOf(main), sides.left(), sides.right());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.INVENTORY})
    public static VisionLoadoutSnapshot toPaintSnapshot(@InfoParam(ParamTag.EVIDENCE) VisionInventoryOverlay overlay) {
        if (overlay == null) return null;
        if (!overlay.paintsHud()) {
            return new VisionLoadoutSnapshot(overlay.getGapStatus(), overlay.getGapReason(), overlay.getSampleTick(),
                    overlay.getSelectedHotbarSlot(), List.of(), List.of(), List.of());
        }
        return new VisionLoadoutSnapshot(null, null, overlay.getSampleTick(), overlay.getSelectedHotbarSlot(),
                mapSlots(overlay.getHotbar()), mapSlots(overlay.getSideLeft()), mapSlots(overlay.getSideRight()));
    }

    private static List<VisionLoadoutSnapshot.Slot> mapSlots(List<VisionInventoryOverlay.Entry> entries) {
        if (entries == null) return List.of();
        return entries.stream().filter(Objects::nonNull).filter(e -> e.getItemId() != null && !e.getItemId().isBlank())
                .map(e -> new VisionLoadoutSnapshot.Slot(e.getNativeSlot(), e.getItemId(), e.getCount(),
                        e.getShortLabel(), e.getIconArgb()))
                .toList();
    }

    private static VisionInventoryOverlay.Entry entry(int nativeSlot, LoadoutView.Slot slot) {
        if (slot == null || slot.getStack() == null || slot.getStack().getItemId() == null) {
            return new VisionInventoryOverlay.Entry(nativeSlot, null, 0, null);
        }
        var stack = slot.getStack();
        int count = stack.getCount() == null ? 0 : stack.getCount();
        return new VisionInventoryOverlay.Entry(nativeSlot, stack.getItemId(), count, shortLabel(stack.getItemId()));
    }

    private static SidePair splitSides(List<VisionInventoryOverlay.Entry> handling) {
        var left = new ArrayList<VisionInventoryOverlay.Entry>();
        var right = new ArrayList<VisionInventoryOverlay.Entry>();
        for (int i = 0; i < handling.size() && (left.size() < MAX_SIDE || right.size() < MAX_SIDE); i++) {
            var entry = handling.get(i);
            if (left.size() <= right.size() && left.size() < MAX_SIDE) left.add(entry);
            else if (right.size() < MAX_SIDE) right.add(entry);
        }
        return new SidePair(List.copyOf(left), List.copyOf(right));
    }

    private record SidePair(List<VisionInventoryOverlay.Entry> left, List<VisionInventoryOverlay.Entry> right) {}

    static String shortLabel(String itemId) {
        if (itemId == null) return null;
        int colon = itemId.indexOf(':');
        String path = colon >= 0 ? itemId.substring(colon + 1) : itemId;
        return path.replace('_', ' ');
    }
}